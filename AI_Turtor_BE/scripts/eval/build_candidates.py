#!/usr/bin/env python3
"""Turn a raw export (export_traces.js) into anonymised evaluation candidates.

Usage:
  python3 -I scripts/eval/build_candidates.py --raw eval-data/raw/export.jsonl --out eval-data/candidates

Writes, under --out (git-ignored):
  candidates.all.jsonl        every exported turn and gold question, anonymised
  candidates.selected.jsonl   ~60 cases spread over the failure types the team should label first
  review/<case_id>.md         one readable packet per selected case
  case_labels.csv             blank label sheet for the selected cases (team fills it in)
  output_labels.csv           blank sheet for the observed outputs (team fills it in)
  summary.json                counts only, no text

Tags are triage hints from simple rules. They are not labels and decide nothing.
"""
import argparse
import json
import re
import secrets
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from evalkit import jsonl  # noqa: E402
from evalkit.anonymize import EMAIL, STUDENT_CODE, Redactor  # noqa: E402
from evalkit.labels import CASE_COLUMNS, OUTPUT_COLUMNS, output_sha256, write_csv  # noqa: E402
from evalkit.outcomes import ANSWERED, REFUSED, classify, fold, has_vietnamese_diacritics  # noqa: E402

SCHEMA_VERSION = 1
DISPUTE = re.compile(r"\b(sai|khong dung|bia|nham|khong co trong|ao giac|hallucin\w*|tra loi lai)\b")
# A plain answer carries none of these; plain answers catch false refusals and quality regressions.
PROBLEM_TAGS = {"student_disputed", "cache_hit", "verifier_not_covered", "verifier_flagged_sentences",
                "verifier_unchecked", "refused"}
# (tag, how many selected cases it may contribute), in priority order.
SELECTION_QUOTAS = (
    ("student_disputed", 10), ("verifier_not_covered", 6), ("verifier_flagged_sentences", 6),
    ("verifier_unchecked", 4), ("refused", 8), ("cache_hit", 4), ("pinned_lesson", 4),
    ("long_material", 4), ("has_quiz", 4), ("vi_question_en_material", 4), ("gold", 6), ("answered_plain", 8),
)


def load_salt(path):
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.exists():
        path.write_text(secrets.token_hex(24), encoding="utf-8")
        path.chmod(0o600)
    return path.read_text(encoding="utf-8").strip()


def verifier_reading(raw):
    if raw is None:
        return {"state": "absent"}
    if raw.startswith("check failed") or raw in ("empty check", "nothing to check"):
        return {"state": "unchecked", "raw": raw}
    start, end = raw.find("{"), raw.rfind("}")
    if start >= 0 and end > start:
        try:
            node = json.loads(raw[start:end + 1])
            if isinstance(node.get("covered"), bool):
                unsupported = [u for u in node.get("unsupported") or [] if isinstance(u, str) and u.strip()]
                return {"state": "parsed", "covered": node["covered"], "unsupported": unsupported, "raw": raw}
        except json.JSONDecodeError:
            pass
    return {"state": "unparseable", "raw": raw}


def trace_parts(trace):
    parts = {"request_status": None, "duration_ms": None, "outputs": {}, "worker_status": {}}
    if not trace:
        return parts
    for event in trace.get("events") or []:
        worker, status = event.get("workerId"), event.get("status")
        if event.get("stage") == "REQUEST" and status != "STARTED":
            parts["request_status"] = status
            parts["duration_ms"] = event.get("durationMs") or parts["duration_ms"]
        if status == "OUTPUT" and worker:
            parts["outputs"][worker] = event.get("output")
        elif worker:
            parts["worker_status"][worker] = status
    return parts


def mostly_ascii(text):
    letters = [ch for ch in (text or "") if ch.isalpha()]
    return bool(letters) and sum(1 for ch in letters if ch.isascii()) / len(letters) > 0.97


def turn_case(turn, redact):
    parts = trace_parts(turn.get("trace"))
    outputs = parts["outputs"]
    verdict = verifier_reading(outputs.get("grounding-check"))
    answer = turn["answer"]["text"] or ""
    outcome = classify(answer, escalated=bool(turn["answer"].get("escalationId")))
    material = outputs.get("grounding-material")
    question = turn["question"]["text"] or ""
    route = turn.get("route") or {}
    mode_hint = " ".join(str(v) for v in (turn.get("mode"), route.get("mode"), route.get("subIntent"),
                                           route.get("strategy")) if v)
    tags = []
    if outcome == REFUSED:
        tags.append("refused")
    if outcome == ANSWERED:
        tags.append("answered")
    if turn.get("nextStudentMessage") and DISPUTE.search(fold(turn["nextStudentMessage"])):
        tags.append("student_disputed")
    if parts["request_status"] == "CACHED":
        tags.append("cache_hit")
    if verdict["state"] == "parsed" and not verdict["covered"]:
        tags.append("verifier_not_covered")
    if verdict["state"] == "parsed" and verdict["unsupported"]:
        tags.append("verifier_flagged_sentences")
    if verdict["state"] in ("unchecked", "unparseable"):
        tags.append("verifier_unchecked")
    if "lesson_teach" in fold(mode_hint):
        tags.append("pinned_lesson")
    if material and len(material) >= 4900:
        tags.append("long_material")
    if "kiem tra hieu" in fold(answer):
        tags.append("has_quiz")
    if "bai tap co huong dan" in fold(answer):
        tags.append("has_practice")
    if has_vietnamese_diacritics(question) and material and mostly_ascii(material):
        tags.append("vi_question_en_material")
    if turn.get("history"):
        tags.append("multi_turn")
    if not turn.get("trace"):
        tags.append("trace_ambiguous" if turn.get("traceLinkCandidates", 0) > 1 else "trace_unlinked")
    if outcome == ANSWERED and not set(tags) & PROBLEM_TAGS:
        tags.append("answered_plain")

    sources = [{
        "chunk_id": s.get("chunkId"), "material_id": s.get("materialId"),
        "material_title": redact.text(s.get("materialTitle")), "chapter": redact.text(s.get("chapter")),
        "page_start": s.get("pageStart"), "page_end": s.get("pageEnd"), "excerpt": redact.text(s.get("excerpt")),
    } for s in turn["answer"].get("sources") or []]
    observed_answer = redact.text(answer)
    return {
        "schema_version": SCHEMA_VERSION,
        "case_id": redact.pseudonym("case", turn["assistantMessageId"]),
        "source": "trace",
        "course_id": turn.get("courseId"),
        "class_id": turn.get("classId"),
        "teaching_mode": "LESSON_TEACH" if "pinned_lesson" in tags else None,
        "route": route,
        "student": redact.pseudonym("student", turn.get("userId")),
        "conversation": redact.pseudonym("conversation", turn.get("conversationId")),
        "question": redact.text(question),
        "conversation_context": [{"role": h["role"], "text": redact.text(h["text"])} for h in turn.get("history") or []],
        "next_student_message": redact.text(turn.get("nextStudentMessage")),
        "observed": {
            "at": turn["answer"].get("createdAt"),
            "answer": observed_answer,
            "answer_sha256": output_sha256(observed_answer),
            "outcome": outcome,
            "grounding_type": turn["answer"].get("groundingType"),
            "confidence": turn["answer"].get("confidence"),
            "teaching_strategy": turn["answer"].get("teachingStrategy"),
            "request_status": parts["request_status"],
            "duration_ms": parts["duration_ms"],
            "worker_status": parts["worker_status"],
            "worker1_output": redact.text(outputs.get("worker-1")),
            "quiz_output": redact.text(outputs.get("worker-2")),
            "grounding_check": {k: (redact.text(v) if isinstance(v, str) else v) for k, v in verdict.items()},
        },
        "material_snapshot": {
            "kind": "verifier-material" if material else None,
            "note": "Text the grounding check read (at most 5000 chars), not the full Worker 1 context. "
                    "Re-capture with run_eval.py --mode retrieval for a frozen snapshot." if material else
                    "No material recorded for this turn.",
            "context": redact.text(material),
            "chunks": [],
        },
        "sources": sources,
        "model": {"recorded": None, "note": "Traces record 'active-provider-chain', not the model that answered."},
        "prompt_version": None,
        "trace_link": (turn.get("trace") or {}).get("link"),
        "tags": tags,
    }


def gold_case(gold, redact):
    tags = ["gold"] + (["gold_indexed"] if gold.get("status") == "INDEXED" else [])
    answer = redact.text(gold.get("examAiAnswer"))
    return {
        "schema_version": SCHEMA_VERSION,
        "case_id": redact.pseudonym("case", "gold:" + str(gold["goldId"])),
        "source": "gold_qa",
        "course_id": gold.get("courseId"),
        "class_id": None,
        "teaching_mode": None,
        "question": redact.text(gold.get("question")),
        "conversation_context": [],
        "reference_points": redact.text(gold.get("goldAnswer")),
        "gold_usage": gold.get("usage"),
        "gold_status": gold.get("status"),
        "observed": {
            "answer": answer,
            "answer_sha256": output_sha256(answer) if answer else None,
            "outcome": classify(answer) if answer else None,
            "note": "Answer from the expert exam run, not from a student turn.",
        },
        "material_snapshot": {"kind": None, "note": "Capture with run_eval.py --mode retrieval.", "context": None,
                              "chunks": []},
        "sources": [],
        "model": {"recorded": None},
        "prompt_version": None,
        "tags": tags,
    }


def select(cases, limit):
    chosen, seen_questions = [], set()

    def take(case):
        key = fold(case.get("question"))[:200]
        if case["case_id"] in {c["case_id"] for c in chosen} or key in seen_questions or not key:
            return False
        chosen.append(case)
        seen_questions.add(key)
        return True

    ordered = sorted(cases, key=lambda c: (c.get("observed") or {}).get("at") or "", reverse=True)
    for tag, quota in SELECTION_QUOTAS:
        taken = 0
        for case in ordered:
            if len(chosen) >= limit or taken >= quota:
                break
            if tag in case["tags"] and take(case):
                taken += 1
    for case in ordered:
        if len(chosen) >= limit:
            break
        take(case)
    return chosen


def residual_pii(cases, redact):
    text = json.dumps(cases, ensure_ascii=False)
    leftovers = len(EMAIL.findall(text)) + len(STUDENT_CODE.findall(text))
    before = dict(redact.counts)
    redact.text(text)
    names = redact.counts["person"] - before["person"]
    redact.counts.update(before)
    return leftovers + names


def review_packet(case):
    observed = case.get("observed") or {}
    lines = [f"# Ca {case['case_id']}", "",
             f"- Nguồn: {case['source']} · Môn: {case.get('course_id')} · Thẻ gợi ý (không phải nhãn): "
             + ", ".join(case["tags"]), ""]
    if case.get("conversation_context"):
        lines += ["## Ngữ cảnh hội thoại trước đó", ""]
        lines += [f"- **{h['role']}**: {h['text']}" for h in case["conversation_context"]]
        lines.append("")
    lines += ["## Câu hỏi", "", case.get("question") or "", ""]
    if case.get("reference_points"):
        lines += ["## Ý chính do giáo viên viết", "", case["reference_points"], ""]
    lines += ["## Câu trả lời đã quan sát", "",
              f"Kết quả đọc tự động: `{observed.get('outcome')}` · sha256 `{observed.get('answer_sha256')}`", "",
              observed.get("answer") or "(không có)", ""]
    check = observed.get("grounding_check")
    if check:
        lines += ["## Bộ kiểm tra grounding đã trả về", "", "```", json.dumps(check, ensure_ascii=False, indent=2),
                  "```", ""]
    snapshot = case.get("material_snapshot") or {}
    lines += ["## Tài liệu", "", snapshot.get("note") or "", ""]
    if snapshot.get("context"):
        lines += ["```text", snapshot["context"], "```", ""]
    for s in case.get("sources") or []:
        lines += [f"- `{s.get('chunk_id')}` {s.get('material_title') or ''} {s.get('chapter') or ''} "
                  f"(tr. {s.get('page_start')}–{s.get('page_end')})", f"  > {s.get('excerpt') or ''}"]
    if case.get("next_student_message"):
        lines += ["", "## Tin nhắn tiếp theo của sinh viên", "", case["next_student_message"]]
    return "\n".join(lines) + "\n"


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--raw", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--select", type=int, default=60)
    parser.add_argument("--salt-file", type=Path, default=None,
                        help="default: <out>/../.pseudonym-salt (keep it private; same salt = same ids)")
    args = parser.parse_args(argv)

    rows = jsonl.read(args.raw)
    salt = load_salt(args.salt_file or args.out.parent / ".pseudonym-salt")
    redact = Redactor(salt, [r for r in rows if r.get("kind") == "pii"])
    cases = [turn_case(r, redact) for r in rows if r.get("kind") == "turn"]
    cases += [gold_case(r, redact) for r in rows if r.get("kind") == "gold"]
    selected = select(cases, args.select)
    leftovers = residual_pii(cases, redact)

    args.out.mkdir(parents=True, exist_ok=True)
    (args.out / "review").mkdir(exist_ok=True)
    jsonl.write(args.out / "candidates.all.jsonl", cases)
    jsonl.write(args.out / "candidates.selected.jsonl", selected)
    for case in selected:
        (args.out / "review" / f"{case['case_id']}.md").write_text(review_packet(case), encoding="utf-8")
    write_csv(args.out / "case_labels.csv", CASE_COLUMNS, [{"case_id": c["case_id"]} for c in selected])
    write_csv(args.out / "output_labels.csv", OUTPUT_COLUMNS,
              [{"case_id": c["case_id"], "output_sha256": c["observed"]["answer_sha256"]}
               for c in selected if (c.get("observed") or {}).get("answer_sha256")])

    tag_counts = {}
    for case in cases:
        for tag in case["tags"]:
            tag_counts[tag] = tag_counts.get(tag, 0) + 1
    summary = {
        "export_summary": next((r for r in rows if r.get("kind") == "summary"), None),
        "cases": len(cases),
        "selected": len(selected),
        "tags_all": dict(sorted(tag_counts.items())),
        "tags_selected": {tag: sum(1 for c in selected if tag in c["tags"]) for tag, _ in SELECTION_QUOTAS},
        "redactions": redact.counts,
        "residual_pii_hits": leftovers,
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2))
    if leftovers:
        print(f"WARNING: {leftovers} possible personal-data hits remain; review before sharing.", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
