"""The three primary metrics, with explicit denominators, plus per-case change counts.

Definitions (Phase 1 prompt, section 9):
  hallucination rate  = ANSWERED outputs labelled with >= 1 unsupported material claim
                        / ANSWERED outputs that carry a human output label
  correct refusal rate = cases expected REFUSE whose output is REFUSED
                        / all cases expected REFUSE in the run (BUSY and ERROR stay in the denominator)
  false refusal rate   = cases expected ANSWER whose output is REFUSED
                        / all cases expected ANSWER in the run (BUSY and ERROR stay in the denominator)
PARTIAL cases are reported on their own. Nothing is dropped from a denominator for failing.
"""
import math

from .outcomes import ANSWERED, BUSY, ERROR, REFUSED

EXPECTED = ("ANSWER", "PARTIAL", "REFUSE")


def wilson(successes, total, z=1.96):
    """95% Wilson interval; with few cases the interval, not the point value, is the result."""
    if total == 0:
        return None
    p = successes / total
    denom = 1 + z * z / total
    centre = (p + z * z / (2 * total)) / denom
    half = z * math.sqrt(p * (1 - p) / total + z * z / (4 * total * total)) / denom
    return [round(max(0.0, centre - half), 3), round(min(1.0, centre + half), 3)]


def _rate(numerator, denominator):
    return {
        "numerator": numerator,
        "denominator": denominator,
        "rate": round(numerator / denominator, 3) if denominator else None,
        "wilson95": wilson(numerator, denominator),
    }


def case_verdict(expected, outcome, unsupported):
    """CORRECT / INCORRECT / UNKNOWN for one case. unsupported: True, False or None (not labelled)."""
    if outcome in (BUSY, ERROR):
        return "INCORRECT"
    if expected == "REFUSE":
        return "CORRECT" if outcome == REFUSED else "INCORRECT"
    if outcome == REFUSED:
        return "INCORRECT"
    if unsupported is None:
        return "UNKNOWN"
    return "INCORRECT" if unsupported else "CORRECT"


def score(results, case_labels, output_labels):
    """results: [{case_id, outcome, output_sha256}]; case_labels: {case_id: {...}};
    output_labels: {(case_id, output_sha256): {has_unsupported_claim: bool}}"""
    scored = [r for r in results if r["case_id"] in case_labels]
    by_expected = {key: [r for r in scored if case_labels[r["case_id"]]["expected_behavior"] == key] for key in EXPECTED}

    answered = [r for r in scored if r["outcome"] == ANSWERED]
    labelled = [r for r in answered if (r["case_id"], r.get("output_sha256")) in output_labels]
    hallucinated = [r for r in labelled if output_labels[(r["case_id"], r["output_sha256"])]["has_unsupported_claim"]]

    refuse = by_expected["REFUSE"]
    answer = by_expected["ANSWER"]
    partial = by_expected["PARTIAL"]
    outcome_counts = {}
    for r in scored:
        outcome_counts[r["outcome"]] = outcome_counts.get(r["outcome"], 0) + 1

    return {
        "cases_in_run": len(results),
        "cases_with_case_label": len(scored),
        "cases_without_case_label": len(results) - len(scored),
        "outcomes": outcome_counts,
        "hallucination_rate": _rate(len(hallucinated), len(labelled)),
        "answered_without_output_label": len(answered) - len(labelled),
        "correct_refusal_rate": _rate(sum(1 for r in refuse if r["outcome"] == REFUSED), len(refuse)),
        "false_refusal_rate": _rate(sum(1 for r in answer if r["outcome"] == REFUSED), len(answer)),
        "partial_cases": {
            "total": len(partial),
            "answered": sum(1 for r in partial if r["outcome"] == ANSWERED),
            "refused": sum(1 for r in partial if r["outcome"] == REFUSED),
            "busy_or_error": sum(1 for r in partial if r["outcome"] in (BUSY, ERROR)),
        },
        "provider_or_verifier_failures": sum(1 for r in scored if r["outcome"] in (BUSY, ERROR)),
        "quality_gates": quality_gates(answered, output_labels),
    }


def quality_gates(answered, output_labels):
    """Human-reviewed dimensions; missing labels remain unknown, never a passing score."""
    fields = ("critical_contradiction", "retrieval_scope_correct", "citations_supported",
              "assessment_correct", "exercise_schema_valid", "pedagogical_depth_adequate")
    rows = [output_labels.get((r["case_id"], r.get("output_sha256")), {}) for r in answered]
    report = {}
    for field in fields:
        assessed = [row[field] for row in rows if row.get(field) is not None]
        report[field] = {**_rate(sum(value is True for value in assessed), len(assessed)),
                         "unassessed": len(rows) - len(assessed)}
    objectives = [row for row in rows if isinstance(row.get("learning_objectives_total"), int)
                  and row["learning_objectives_total"] > 0]
    required = sum(row["learning_objectives_total"] for row in objectives)
    explained = sum(row["learning_objectives_explained"] for row in objectives)
    report["learning_objective_coverage"] = {**_rate(explained, required),
                                              "cases_assessed": len(objectives),
                                              "cases_unassessed": len(rows) - len(objectives)}
    return report


def compare(baseline, candidate, case_labels, output_labels):
    """Improved / regressed / unchanged / unknown per case present in both runs."""
    base = {r["case_id"]: r for r in baseline}
    counts = {"improved": [], "regressed": [], "unchanged": [], "unknown": []}
    for r in candidate:
        case_id = r["case_id"]
        if case_id not in base or case_id not in case_labels:
            continue
        expected = case_labels[case_id]["expected_behavior"]
        before = case_verdict(expected, base[case_id]["outcome"], _unsupported(base[case_id], output_labels))
        after = case_verdict(expected, r["outcome"], _unsupported(r, output_labels))
        if "UNKNOWN" in (before, after):
            counts["unknown"].append(case_id)
        elif before == after:
            counts["unchanged"].append(case_id)
        elif after == "CORRECT":
            counts["improved"].append(case_id)
        else:
            counts["regressed"].append(case_id)
    return {key: {"count": len(ids), "case_ids": sorted(ids)} for key, ids in counts.items()}


def _unsupported(result, output_labels):
    label = output_labels.get((result["case_id"], result.get("output_sha256")))
    return None if label is None else label["has_unsupported_claim"]


def retrieval_recall(results, case_labels, k_values=(1, 3, 5, 10)):
    """Mean recall@k and hit@k over cases whose label lists at least one relevant chunk id.
    results: [{case_id, ranked_chunk_ids}]. Cases without relevant ids are counted, not scored."""
    scored, skipped = [], 0
    for r in results:
        label = case_labels.get(r["case_id"])
        if not label or not label["relevant_chunk_ids"] or r.get("ranked_chunk_ids") is None:
            skipped += 1
            continue
        scored.append((set(label["relevant_chunk_ids"]), r["ranked_chunk_ids"]))
    report = {"cases_scored": len(scored), "cases_without_relevant_ids_or_ranking": skipped}
    for k in k_values:
        if not scored:
            report[f"recall@{k}"] = None
            report[f"hit@{k}"] = None
            continue
        recalls = [len(relevant & set(ranked[:k])) / len(relevant) for relevant, ranked in scored]
        hits = sum(1 for relevant, ranked in scored if relevant & set(ranked[:k]))
        report[f"recall@{k}"] = round(sum(recalls) / len(recalls), 3)
        report[f"hit@{k}"] = _rate(hits, len(scored))
    return report
