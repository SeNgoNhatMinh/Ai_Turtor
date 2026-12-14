#!/usr/bin/env python3
"""Bounded evaluation runner for the AI Tutor. See scripts/eval/README.md.

  estimate      calls, tokens, time and cost of a run; no network
  run           execute one mode; live modes need --live and an approved budget file
                  observed   score what production already answered (no network)
                  retrieval  /api/admin/eval/retrieval; also writes frozen_material.jsonl
                  frozen     /api/admin/eval/frozen-answer on frozen_material.jsonl
                  e2e        /api/ai/query as a test student, persist=false
  review-sheet  outputs of a run that still need a human label
  score         the three primary metrics (+ recall@k, calls, latency, change vs a baseline run)
"""
import argparse
import hashlib
import json
import os
import statistics
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from evalkit import jsonl  # noqa: E402
from evalkit.backend import Backend, BackendLog, HostNotAllowed, RateLimited, check_host  # noqa: E402
from evalkit.budget import BudgetError, RunBudget, estimate, load_budget, require_approval  # noqa: E402
from evalkit.labels import OUTPUT_COLUMNS, QUALITY_COLUMNS, LabelError, load_case_labels, load_output_labels, output_sha256, write_csv  # noqa: E402
from evalkit.metrics import compare, retrieval_recall, score  # noqa: E402
from evalkit.outcomes import ERROR, classify  # noqa: E402

LIVE_MODES = ("retrieval", "frozen", "e2e")
MAX_CONSECUTIVE_ERRORS = 3
TOKEN_ENV = {"retrieval": "EVAL_ADMIN_TOKEN", "frozen": "EVAL_ADMIN_TOKEN", "e2e": "EVAL_STUDENT_TOKEN"}


def sha256_file(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest() if path else None


def latest_by_case(rows):
    latest = {}
    for row in rows:
        latest[row["case_id"]] = row
    return list(latest.values())


def load_results(run_dir):
    path = Path(run_dir) / "results.jsonl"
    return latest_by_case(jsonl.read(path)) if path.exists() else []


# ---------------------------------------------------------------- estimate

def cmd_estimate(args):
    cases = jsonl.read(args.cases)
    budget = load_budget(args.budget)
    report = estimate(args.mode, min(len(cases), budget.get("max_cases") or len(cases)), budget)
    print(json.dumps(report, indent=2))
    return 0


# ---------------------------------------------------------------- run

def observed_row(case):
    observed = case.get("observed") or {}
    answer = observed.get("answer")
    if answer is None:
        return None
    return {"case_id": case["case_id"], "mode": "observed", "outcome": observed.get("outcome") or classify(answer),
            "output_sha256": observed.get("answer_sha256") or output_sha256(answer), "answer": answer,
            "latency_ms": observed.get("duration_ms"), "llm_calls": None, "models": None}


def request_for(mode, case, material):
    query = {"question": case["question"], "courseId": case["course_id"], "classId": case.get("class_id"),
             "teachingMode": case.get("teaching_mode")}
    if mode == "retrieval":
        return "/api/admin/eval/retrieval", query
    if mode == "frozen":
        snapshot = material.get(case["case_id"])
        if snapshot is None:
            return None, None
        return "/api/admin/eval/frozen-answer", {
            "query": query, "retrievalQuestion": snapshot.get("retrievalQuestion"),
            "context": snapshot["context"], "chunks": snapshot.get("chunks") or [],
            "sourceLabels": snapshot.get("sourceLabels") or [], "confidence": snapshot.get("confidence")}
    return "/api/ai/query", {"question": case["question"], "courseId": case["course_id"],
                             "classId": case.get("class_id"), "persist": False}


def result_row(mode, case, status, payload, latency, calls):
    row = {"case_id": case["case_id"], "mode": mode, "http_status": status, "latency_ms": latency,
           "llm_calls": None if calls is None else len(calls),
           "models": None if calls is None else sorted({c["model"] for c in calls if c.get("model")}),
           "operations": None if calls is None else [c["operation"] for c in calls]}
    if status != 200 or not isinstance(payload, dict):
        row.update(outcome=ERROR, error=(payload or {}).get("error") if isinstance(payload, dict) else None,
                   output_sha256=None)
        return row
    if mode == "retrieval":
        row.update(outcome="RETRIEVED", ranked_chunk_ids=[c.get("chunkId") for c in payload.get("chunks") or []],
                   blocked_before_generation=payload.get("blockedBeforeGeneration"),
                   context_chars=len(payload.get("context") or ""))
        return row
    answer = payload.get("answer") or ""
    escalated = payload.get("escalationRecommended") or payload.get("escalated")
    row.update(outcome=classify(answer, escalated=bool(escalated), outcome_field=payload.get("outcome")),
               answer=answer, output_sha256=output_sha256(answer),
               cited_chunk_ids=payload.get("citedChunkIds"), ai_trace_id=payload.get("aiTraceId"))
    return row


def frozen_snapshot(case_id, payload):
    chunks = [{"chunkId": c.get("chunkId"), "materialId": c.get("materialId"), "content": c.get("content"),
               "score": c.get("score"), "chapterTitle": c.get("chapterTitle"), "sectionTitle": c.get("sectionTitle")}
              for c in payload.get("chunks") or []]
    return {"case_id": case_id, "retrievalQuestion": payload.get("retrievalQuestion"),
            "context": payload.get("context"), "chunks": chunks, "sourceLabels": payload.get("sourceLabels"),
            "confidence": payload.get("confidence"),
            "captured_at": datetime.now(timezone.utc).isoformat(timespec="seconds")}


def prepare_out_dir(args, cases_sha):
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    manifest_path = out / "manifest.json"
    fingerprint = {"mode": args.mode, "cases_sha256": cases_sha, "material_sha256": sha256_file(args.material),
                   "base_url": args.base_url, "git_commit": args.git_commit}
    if manifest_path.exists():
        previous = json.loads(manifest_path.read_text(encoding="utf-8"))
        changed = [k for k, v in fingerprint.items() if previous.get(k) != v]
        if changed:
            raise SystemExit(f"{out} belongs to a different run ({', '.join(changed)} changed); use a new --out")
    else:
        manifest_path.write_text(json.dumps({**fingerprint, "started_at": datetime.now(timezone.utc).isoformat(
            timespec="seconds")}, indent=2), encoding="utf-8")
    return out


def cmd_run(args):
    cases = jsonl.read(args.cases)
    out = prepare_out_dir(args, sha256_file(args.cases))
    results_path = out / "results.jsonl"
    done = {r["case_id"] for r in load_results(out) if not args.retry_errors or r["outcome"] != ERROR}

    if args.mode == "observed":
        written = 0
        for case in cases:
            row = observed_row(case)
            if row and case["case_id"] not in done:
                jsonl.append(results_path, row)
                written += 1
        print(f"observed: {written} rows written to {results_path}")
        return 0

    budget = load_budget(args.budget)
    pending = [c for c in cases if c["case_id"] not in done]
    print(json.dumps(estimate(args.mode, min(len(pending), budget["max_cases"] or len(pending)), budget), indent=2))
    if not args.live:
        print("Dry run: nothing was sent. Add --live with an approved budget to execute.")
        return 0
    try:
        require_approval(budget)
        check_host(args.base_url, tuple(args.allow_host or ()))
    except (BudgetError, HostNotAllowed) as error:
        print(f"refused: {error}", file=sys.stderr)
        return 2
    token = os.environ.get(TOKEN_ENV[args.mode])
    if not token:
        print(f"refused: set {TOKEN_ENV[args.mode]}", file=sys.stderr)
        return 2

    material = {}
    if args.mode == "frozen":
        if not args.material:
            print("refused: --material frozen_material.jsonl is required for frozen mode", file=sys.stderr)
            return 2
        material = {row["case_id"]: row for row in latest_by_case(jsonl.read(args.material))}

    backend = Backend(args.base_url, token, timeout=args.timeout)
    log = BackendLog(args.backend_log) if args.backend_log else None
    guard = RunBudget(budget, args.mode)
    consecutive_errors = 0
    stop = None
    for case in pending:
        stop = guard.stop_reason()
        if stop:
            break
        path, body = request_for(args.mode, case, material)
        if path is None:
            jsonl.append(results_path, {"case_id": case["case_id"], "mode": args.mode, "outcome": "SKIPPED",
                                        "error": "no frozen material for this case"})
            continue
        if log:
            log.mark()
        try:
            status, payload, latency, _ = backend.post(path, body)
        except RateLimited as error:
            stop = str(error)
            guard.record_case(None)
            break
        calls = log.calls_since_mark() if log else None
        usage = log.usage_since_mark() if log else None
        guard.record_case(None if calls is None else len(calls))
        row = result_row(args.mode, case, status, payload, latency, calls)
        row["token_usage"] = usage
        jsonl.append(results_path, row)
        if args.mode == "retrieval" and row["outcome"] != ERROR:
            jsonl.append(out / "frozen_material.jsonl", frozen_snapshot(case["case_id"], payload))
        consecutive_errors = consecutive_errors + 1 if row["outcome"] == ERROR else 0
        if consecutive_errors >= MAX_CONSECUTIVE_ERRORS:
            stop = f"{MAX_CONSECUTIVE_ERRORS} failures in a row"
            break
        time.sleep(budget["min_interval_seconds"])
    summary = {"stopped": stop, "cases_run": guard.cases, "logical_calls_charged": guard.calls,
               "tokens_charged_upper_bound": guard.tokens}
    print(json.dumps(summary, indent=2))
    return 0 if stop is None else 3


# ---------------------------------------------------------------- review-sheet

def cmd_review_sheet(args):
    cases = {c["case_id"]: c for c in jsonl.read(args.cases)}
    labelled = load_output_labels(args.output_labels) if args.output_labels else {}
    rows = []
    for r in load_results(args.run):
        if not r.get("output_sha256") or (r["case_id"], r["output_sha256"]) in labelled:
            continue
        rows.append({"case_id": r["case_id"], "output_sha256": r["output_sha256"],
                     "question": (cases.get(r["case_id"]) or {}).get("question"), "outcome": r["outcome"],
                     "answer": r.get("answer")})
    write_csv(args.out, OUTPUT_COLUMNS + QUALITY_COLUMNS + ("question", "outcome", "answer"), rows)
    print(f"{len(rows)} outputs need a label -> {args.out}")
    return 0


# ---------------------------------------------------------------- score

def call_and_latency(results):
    latencies = [r["latency_ms"] for r in results if isinstance(r.get("latency_ms"), (int, float))]
    calls = [r["llm_calls"] for r in results if isinstance(r.get("llm_calls"), int)]

    def spread(values):
        if not values:
            return None
        ordered = sorted(values)
        return {"n": len(values), "mean": round(statistics.mean(values), 1), "median": statistics.median(values),
                "p90": ordered[min(len(ordered) - 1, int(0.9 * len(ordered)))], "max": ordered[-1]}

    models = {}
    for r in results:
        for model in r.get("models") or []:
            models[model] = models.get(model, 0) + 1
    usages = [r["token_usage"] for r in results if isinstance(r.get("token_usage"), dict)]
    return {"latency_ms": spread(latencies), "llm_calls_per_turn": spread(calls),
            "cases_without_call_count": len(results) - len(calls), "models_seen": models,
            "input_tokens_per_turn": spread([u["input_tokens"] for u in usages]),
            "output_tokens_per_turn": spread([u["output_tokens"] for u in usages]),
            "cases_without_token_usage": len(results) - len(usages)}


def cmd_score(args):
    try:
        case_labels = load_case_labels(args.case_labels, allow_holdout=args.final_gate)
        output_labels = load_output_labels(args.output_labels) if args.output_labels else {}
    except LabelError as error:
        print(f"refused: {error}", file=sys.stderr)
        return 2
    results = load_results(args.run)
    generation = [r for r in results if r.get("outcome") not in ("RETRIEVED", "SKIPPED")]
    report = {"run": str(args.run), "scored_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
              "final_gate": args.final_gate,
              "primary": score(generation, case_labels, output_labels) if generation else None,
              "retrieval": retrieval_recall([r for r in results if r.get("outcome") == "RETRIEVED"], case_labels),
              "cost": call_and_latency(results),
              "skipped": sum(1 for r in results if r.get("outcome") == "SKIPPED")}
    if args.baseline_run:
        report["change_vs_baseline"] = compare(load_results(args.baseline_run), generation, case_labels, output_labels)
    text = json.dumps(report, ensure_ascii=False, indent=2)
    print(text)
    if args.report:
        Path(args.report).write_text(text, encoding="utf-8")
    return 0


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("estimate")
    p.add_argument("--cases", required=True)
    p.add_argument("--mode", required=True, choices=("observed",) + LIVE_MODES)
    p.add_argument("--budget", required=True)
    p.set_defaults(func=cmd_estimate)

    p = sub.add_parser("run")
    p.add_argument("--mode", required=True, choices=("observed",) + LIVE_MODES)
    p.add_argument("--cases", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--budget")
    p.add_argument("--base-url", default="http://localhost:8080")
    p.add_argument("--allow-host", action="append", help="a non-private host that may be called (staging only)")
    p.add_argument("--material", help="frozen_material.jsonl from a retrieval run (frozen mode)")
    p.add_argument("--backend-log", help="backend log file; counts LLM calls and models per case")
    p.add_argument("--git-commit", help="backend commit under test, stored in the run manifest")
    p.add_argument("--timeout", type=int, default=240)
    p.add_argument("--retry-errors", action="store_true", help="run again the cases whose last outcome was ERROR")
    p.add_argument("--live", action="store_true", help="actually call the backend")
    p.set_defaults(func=cmd_run)

    p = sub.add_parser("review-sheet")
    p.add_argument("--run", required=True)
    p.add_argument("--cases", required=True)
    p.add_argument("--output-labels")
    p.add_argument("--out", required=True)
    p.set_defaults(func=cmd_review_sheet)

    p = sub.add_parser("score")
    p.add_argument("--run", required=True)
    p.add_argument("--case-labels", required=True)
    p.add_argument("--output-labels")
    p.add_argument("--baseline-run")
    p.add_argument("--report")
    p.add_argument("--final-gate", action="store_true", help="team only: allow holdout labels")
    p.set_defaults(func=cmd_score)

    args = parser.parse_args(argv)
    if args.command == "run" and args.mode != "observed" and not args.budget:
        parser.error("--budget is required for live modes")
    return args.func(args)


if __name__ == "__main__":
    sys.exit(main())
