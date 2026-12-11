"""API budget: estimate before a live run, enforce during it.

Call counts per case come from reading the code (see REMEDIATION_CHECKPOINT.md, H9 and phase 3).
They are logical calls; each one may use up to max_provider_attempts_per_call provider attempts.
Token figures are planning estimates; a run reports the measured ones from the backend's
"LLM token usage" log lines (phase 2).
"""
import json
import time

# Logical LLM calls per case, by evaluation mode (phase 3 code).
#   frozen   : Worker 1, Worker 2 quiz (up to 3 attempts), Worker 3 deep study (up to 3), grounding
#              check of the lesson (one per 3,000 characters, each retried once when it fails) and of
#              the quiz/exercise (same rule); conditional: recovery retry, guided-practice writer,
#              Vietnamese diacritics pass. A [[NOT_IN_MATERIAL]] reply ends the case after Worker 1.
#   e2e      : frozen + intent classifier, question normalisation, scope gate (+ recheck), query rewrite.
#   retrieval: query rewrite (plus one embedding request, not counted as generation).
DEFAULT_CALLS_PER_CASE = {
    "observed": {"expected": 0, "max": 0},
    "retrieval": {"expected": 1, "max": 1},
    "frozen": {"expected": 5, "max": 21},
    "e2e": {"expected": 9, "max": 26},
}
DEFAULT_PER_CALL_TOKENS = {"input_expected": 3500, "input_max": 5000, "output_expected": 600, "output_max": 2048}
REQUIRED_APPROVAL_FIELDS = ("approved_by", "approved_at")
REQUIRED_POSITIVE_LIMITS = ("max_cases", "max_logical_calls", "max_estimated_tokens", "deadline_minutes")


class BudgetError(Exception):
    pass


def load_budget(path):
    with open(path, encoding="utf-8") as handle:
        budget = json.load(handle)
    budget.setdefault("calls_per_case", {})
    for mode, calls in DEFAULT_CALLS_PER_CASE.items():
        budget["calls_per_case"].setdefault(mode, dict(calls))
    budget.setdefault("per_call_tokens", dict(DEFAULT_PER_CALL_TOKENS))
    budget.setdefault("max_provider_attempts_per_call", 8)
    budget.setdefault("min_interval_seconds", 0)
    budget.setdefault("provider_limits", {})
    budget.setdefault("cost_per_million_tokens_usd", {"input": 0, "output": 0})
    return budget


def require_approval(budget):
    """A live run needs a budget the team signed off: who, when, and every limit above zero."""
    missing = [field for field in REQUIRED_APPROVAL_FIELDS if not str(budget.get(field) or "").strip()]
    not_positive = [field for field in REQUIRED_POSITIVE_LIMITS if not _positive(budget.get(field))]
    if missing or not_positive:
        raise BudgetError("budget is not approved; missing " + ", ".join(missing + not_positive))


def estimate(mode, case_count, budget):
    calls = budget["calls_per_case"][mode]
    tokens = budget["per_call_tokens"]
    expected_calls = calls["expected"] * case_count
    max_calls = calls["max"] * case_count
    expected_in = expected_calls * tokens["input_expected"]
    expected_out = expected_calls * tokens["output_expected"]
    max_in = max_calls * tokens["input_max"]
    max_out = max_calls * tokens["output_max"]
    tightest_tpm = min((limit.get("tpm") for limit in budget["provider_limits"].values() if limit.get("tpm")),
                       default=None)
    price = budget["cost_per_million_tokens_usd"]
    return {
        "mode": mode,
        "cases": case_count,
        "logical_calls_expected": expected_calls,
        "logical_calls_max": max_calls,
        "provider_attempts_max": max_calls * budget["max_provider_attempts_per_call"],
        "tokens_expected": expected_in + expected_out,
        "tokens_max": max_in + max_out,
        "minutes_at_tightest_tpm": round((expected_in + expected_out) / tightest_tpm, 1) if tightest_tpm else None,
        "cost_usd_expected": round((expected_in * price.get("input", 0) + expected_out * price.get("output", 0)) / 1e6, 4),
        "cost_usd_max": round((max_in * price.get("input", 0) + max_out * price.get("output", 0)) / 1e6, 4),
    }


class RunBudget:
    """Stops a run before a case could push it past an approved limit or the deadline."""

    def __init__(self, budget, mode, clock=time.monotonic):
        self._budget = budget
        self._mode = mode
        self._clock = clock
        self._started = clock()
        self.cases = 0
        self.calls = 0
        self.tokens = 0
        tokens = budget["per_call_tokens"]
        self._case_max_calls = budget["calls_per_case"][mode]["max"]
        self._case_max_tokens = self._case_max_calls * (tokens["input_max"] + tokens["output_max"])

    def stop_reason(self):
        budget = self._budget
        if self._clock() - self._started >= budget["deadline_minutes"] * 60:
            return "deadline reached"
        if self.cases + 1 > budget["max_cases"]:
            return "max_cases reached"
        if self.calls + self._case_max_calls > budget["max_logical_calls"]:
            return "another case could exceed max_logical_calls"
        if self.tokens + self._case_max_tokens > budget["max_estimated_tokens"]:
            return "another case could exceed max_estimated_tokens"
        return None

    def record_case(self, counted_calls=None):
        """counted_calls: calls read from the backend log, or None to charge the per-case maximum."""
        calls = self._case_max_calls if counted_calls is None else max(counted_calls, 0)
        tokens = self._budget["per_call_tokens"]
        self.cases += 1
        self.calls += calls
        self.tokens += calls * (tokens["input_max"] + tokens["output_max"])


def _positive(value):
    try:
        return float(value) > 0
    except (TypeError, ValueError):
        return False
