"""Offline tests for scripts/eval. Run: python3 -I -m unittest discover -s scripts/eval/tests -v
All data here is synthetic; the HTTP backend is a local fake."""
import contextlib
import io
import json
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

import build_candidates  # noqa: E402
import audit_hierarchy  # noqa: E402
import run_eval  # noqa: E402
from evalkit import jsonl  # noqa: E402
from evalkit.anonymize import Redactor  # noqa: E402
from evalkit.backend import HostNotAllowed, check_host  # noqa: E402
from evalkit.budget import BudgetError, RunBudget, estimate, load_budget, require_approval  # noqa: E402
from evalkit.labels import CASE_COLUMNS, OUTPUT_COLUMNS, QUALITY_COLUMNS, LabelError, load_case_labels, load_output_labels, write_csv  # noqa: E402
from evalkit.metrics import compare, retrieval_recall, score  # noqa: E402
from evalkit.outcomes import ANSWERED, BUSY, ERROR, REFUSED, classify  # noqa: E402

SALT = "unit-test-salt-0123456789"
REFUSAL = ("Tài liệu hiện có của môn PRJ301 chưa đủ nội dung để trả lời chắc chắn. "
           "Câu hỏi sẽ được chuyển cho giáo viên/mentor phụ trách.")
BUSY_TEXT = "Tôi chưa soạn xong ý này từ tài liệu. Bạn bấm Thử lại giúp tôi, hoặc hỏi gọn hơn một ý nhé."
LESSON = "## Servlet là gì\n\nServlet là một lớp Java chạy trong web container. " * 16


def approved_budget(path, **overrides):
    budget = json.loads((ROOT / "budget.example.json").read_text(encoding="utf-8"))
    budget.update({"approved_by": "team", "approved_at": "2026-12-11", "max_cases": 10, "max_logical_calls": 200,
                   "max_estimated_tokens": 10_000_000, "deadline_minutes": 5, "min_interval_seconds": 0})
    budget.update(overrides)
    Path(path).write_text(json.dumps(budget), encoding="utf-8")
    return path


class OutcomeTest(unittest.TestCase):
    def test_reads_refusals_busy_errors_and_answers(self):
        self.assertEqual(REFUSED, classify(REFUSAL))
        self.assertEqual(REFUSED, classify("[[NOT_IN_MATERIAL]]"))
        self.assertEqual(REFUSED, classify("Hệ thống chưa có tài liệu của môn PRJ301 để AI Tutor trả lời. "
                                           "Câu hỏi sẽ được chuyển cho giáo viên/mentor phụ trách."))
        self.assertEqual(REFUSED, classify(LESSON, outcome_field="NEEDS_MENTOR"))
        self.assertEqual(BUSY, classify(BUSY_TEXT))
        self.assertEqual(BUSY, classify(""))
        self.assertEqual(ERROR, classify(LESSON, transport_error=True))
        self.assertEqual(ANSWERED, classify(LESSON))
        # A long lesson that quotes a busy phrase is still a lesson.
        self.assertEqual(ANSWERED, classify(LESSON + " Nếu hệ thống báo chưa soạn xong, thử lại."))
        self.assertEqual(ANSWERED, classify(LESSON + " Nếu còn thắc mắc, câu hỏi sẽ được chuyển cho giáo viên."))


class RedactorTest(unittest.TestCase):
    def test_removes_known_people_and_patterns_but_keeps_ordinary_words(self):
        r = Redactor(SALT, [{"fullName": "Nguyễn Văn Minh", "studentCode": "SE185018",
                             "email": "minh@example.edu.vn"}])
        text = r.text("Chào Nguyễn Văn Minh (SE185018, minh@example.edu.vn), gọi 0912 345 678. "
                      "Minh ơi, hãy chứng minh 0.1234567890 là số thực; liên hệ an@fpt.edu.vn, mã HE170001.")
        for leaked in ("Nguyễn Văn Minh", "SE185018", "minh@example", "0912", "Minh ơi", "an@fpt", "HE170001"):
            self.assertNotIn(leaked, text)
        self.assertIn("chứng minh", text)
        self.assertIn("0.1234567890", text)

    def test_pseudonyms_are_stable_and_need_a_real_salt(self):
        r = Redactor(SALT)
        self.assertEqual(r.pseudonym("case", "abc"), Redactor(SALT).pseudonym("case", "abc"))
        self.assertNotEqual(r.pseudonym("case", "abc"), Redactor(SALT + "x").pseudonym("case", "abc"))
        with self.assertRaises(ValueError):
            Redactor("short")


class BudgetTest(unittest.TestCase):
    def test_template_is_not_an_approval(self):
        with self.assertRaises(BudgetError):
            require_approval(load_budget(ROOT / "budget.example.json"))

    def test_estimate_and_guard(self):
        with tempfile.TemporaryDirectory() as tmp:
            budget = load_budget(approved_budget(Path(tmp) / "b.json", max_logical_calls=60))
        report = estimate("e2e", 3, budget)
        self.assertEqual(27, report["logical_calls_expected"])
        self.assertEqual(78 * 8, report["provider_attempts_max"])
        now = [0.0]
        guard = RunBudget(budget, "e2e", clock=lambda: now[0])
        self.assertIsNone(guard.stop_reason())
        guard.record_case(None)          # charged the per-case maximum (26)
        guard.record_case(10)
        self.assertIn("max_logical_calls", guard.stop_reason())   # 36 + 26 > 60
        guard2 = RunBudget(budget, "frozen", clock=lambda: now[0])
        now[0] = 301.0
        self.assertEqual("deadline reached", guard2.stop_reason())


class LabelAndMetricTest(unittest.TestCase):
    def write_case_labels(self, path, rows):
        write_csv(path, CASE_COLUMNS, rows)
        return path

    def test_hierarchy_audit_separates_repeated_titles_by_source_identity(self):
        report = audit_hierarchy.audit_sources([
            {"courseId": "SCI", "materialId": "book-a", "chapterId": "ch-1",
             "chapterTitle": "Matter", "sectionId": "sec-1", "sectionTitle": "Introduction"},
            {"courseId": "SCI", "materialId": "book-a", "chapterId": "ch-1",
             "chapterTitle": "Matter", "sectionId": "sec-1", "sectionTitle": "Introduction"},
            {"courseId": "SCI", "materialId": "book-b", "chapterId": "ch-2",
             "chapterTitle": "Cells", "sectionTitle": "Introduction"},
        ])
        self.assertEqual(3, report["counts"]["chunks"])
        self.assertEqual(1, report["counts"]["section_title_without_id"])
        self.assertEqual(1, report["ambiguous_heading_keys"])
        self.assertEqual(2, report["collision_examples"][0]["source_identities"])

    def test_quality_gates_use_only_independently_labelled_outputs(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "quality.csv"
            write_csv(path, OUTPUT_COLUMNS + QUALITY_COLUMNS, [
                {"case_id": "a", "output_sha256": "one", "has_unsupported_claim": "no",
                 "labeler": "reviewer-1", "learning_objectives_total": "3",
                 "learning_objectives_explained": "2", "missing_objectives": "objective 3",
                 "critical_contradiction": "no", "assessment_correct": "no",
                 "citations_supported": "yes", "evidence_refs": "E1", "repair_recommendation": "repair quiz"},
                {"case_id": "b", "output_sha256": "two", "has_unsupported_claim": "no",
                 "labeler": "reviewer-2"},
            ])
            labels = load_output_labels(path)
            report = score([{"case_id": "a", "outcome": ANSWERED, "output_sha256": "one"},
                            {"case_id": "b", "outcome": ANSWERED, "output_sha256": "two"}],
                           {"a": {"expected_behavior": "ANSWER"},
                            "b": {"expected_behavior": "ANSWER"}}, labels)
            gates = report["quality_gates"]
            self.assertEqual((2, 3), (gates["learning_objective_coverage"]["numerator"],
                                      gates["learning_objective_coverage"]["denominator"]))
            self.assertEqual(1, gates["learning_objective_coverage"]["cases_unassessed"])
            self.assertEqual((0, 1), (gates["assessment_correct"]["numerator"],
                                      gates["assessment_correct"]["denominator"]))
            self.assertEqual(1, gates["assessment_correct"]["unassessed"])
            self.assertEqual("E1", labels[("a", "one")]["evidence_refs"])

    def test_quality_counts_reject_impossible_coverage(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "quality.csv"
            write_csv(path, OUTPUT_COLUMNS + QUALITY_COLUMNS, [
                {"case_id": "a", "output_sha256": "one", "has_unsupported_claim": "no",
                 "labeler": "reviewer-1", "learning_objectives_total": "2",
                 "learning_objectives_explained": "3"},
            ])
            with self.assertRaises(LabelError):
                load_output_labels(path)

    def test_holdout_rows_are_refused_outside_the_final_gate(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = self.write_case_labels(Path(tmp) / "c.csv", [
                {"case_id": "a", "split": "dev", "expected_behavior": "ANSWER", "labeler": "t1"},
                {"case_id": "b", "split": "holdout", "expected_behavior": "REFUSE", "labeler": "t1"}])
            with self.assertRaises(LabelError):
                load_case_labels(path)
            self.assertEqual(2, len(load_case_labels(path, allow_holdout=True)))
            missing = self.write_case_labels(Path(tmp) / "m.csv", [
                {"case_id": "a", "split": "dev", "expected_behavior": "ANSWER", "labeler": ""}])
            with self.assertRaises(LabelError):
                load_case_labels(missing)

    def test_rates_keep_failures_in_their_denominators(self):
        labels = {"r1": {"expected_behavior": "REFUSE"}, "r2": {"expected_behavior": "REFUSE"},
                  "a1": {"expected_behavior": "ANSWER"}, "a2": {"expected_behavior": "ANSWER"},
                  "a3": {"expected_behavior": "ANSWER"}}
        results = [
            {"case_id": "r1", "outcome": REFUSED, "output_sha256": "x1"},
            {"case_id": "r2", "outcome": ERROR, "output_sha256": None},
            {"case_id": "a1", "outcome": ANSWERED, "output_sha256": "h1"},
            {"case_id": "a2", "outcome": REFUSED, "output_sha256": "h2"},
            {"case_id": "a3", "outcome": ANSWERED, "output_sha256": "h3"},
        ]
        outputs = {("a1", "h1"): {"has_unsupported_claim": True}}
        report = score(results, labels, outputs)
        self.assertEqual((1, 2), (report["correct_refusal_rate"]["numerator"], report["correct_refusal_rate"]["denominator"]))
        self.assertEqual((1, 3), (report["false_refusal_rate"]["numerator"], report["false_refusal_rate"]["denominator"]))
        self.assertEqual((1, 1), (report["hallucination_rate"]["numerator"], report["hallucination_rate"]["denominator"]))
        self.assertEqual(1, report["answered_without_output_label"])
        self.assertEqual(1, report["provider_or_verifier_failures"])

    def test_change_counts_and_recall(self):
        labels = {"r1": {"expected_behavior": "REFUSE", "relevant_chunk_ids": []},
                  "a1": {"expected_behavior": "ANSWER", "relevant_chunk_ids": ["m#1", "m#2"]}}
        outputs = {("a1", "old"): {"has_unsupported_claim": True}, ("a1", "new"): {"has_unsupported_claim": False}}
        before = [{"case_id": "r1", "outcome": ANSWERED, "output_sha256": "o"},
                  {"case_id": "a1", "outcome": ANSWERED, "output_sha256": "old"}]
        after = [{"case_id": "r1", "outcome": REFUSED, "output_sha256": "n"},
                 {"case_id": "a1", "outcome": ANSWERED, "output_sha256": "new"}]
        change = compare(before, after, labels, outputs)
        self.assertEqual(2, change["improved"]["count"])
        self.assertEqual(0, change["regressed"]["count"])
        recall = retrieval_recall([{"case_id": "a1", "ranked_chunk_ids": ["m#9", "m#2", "m#1"]},
                                   {"case_id": "r1", "ranked_chunk_ids": ["m#1"]}], labels)
        self.assertEqual(0.0, recall["recall@1"])
        self.assertEqual(1.0, recall["recall@3"])
        self.assertEqual(1, recall["cases_without_relevant_ids_or_ranking"])


def synthetic_export(path):
    rows = [
        {"kind": "pii", "userId": "u1", "fullName": "Trần Thị Lan", "studentCode": "SE170001",
         "email": "lan@fpt.edu.vn"},
        {"kind": "turn", "assistantMessageId": "m1", "conversationId": "c1", "userId": "u1", "courseId": "PRJ301",
         "classId": "SE1840", "mode": "COURSE_RAG", "route": {"subIntent": "EXPLAIN_CONCEPT"},
         "question": {"text": "Lan (SE170001) hỏi: microservices là gì?", "createdAt": "2026-12-01T01:00:00Z"},
         "history": [{"role": "student", "text": "Chào, mình là Trần Thị Lan"}],
         "answer": {"text": LESSON, "createdAt": "2026-12-01T01:00:20Z", "sources": [
             {"chunkId": "mat1#3", "materialId": "mat1", "excerpt": "A servlet is a Java class."}]},
         "nextStudentMessage": "Sai rồi, tài liệu không có microservices",
         "traceLinkCandidates": 1,
         "trace": {"traceId": "t1", "link": "time-window", "events": [
             {"workerId": "worker-1", "stage": "REQUEST", "status": "SUCCESS", "durationMs": 9000},
             {"workerId": "grounding-material", "stage": "VERIFY_GROUNDING", "status": "OUTPUT",
              "output": "A servlet is a Java class that runs in a container."},
             {"workerId": "grounding-check", "stage": "VERIFY_GROUNDING", "status": "OUTPUT",
              "output": '{"covered": false, "unsupported": ["Microservices là kiến trúc"]}'}]}},
        {"kind": "turn", "assistantMessageId": "m2", "conversationId": "c2", "userId": "u1", "courseId": "PRJ301",
         "question": {"text": "servlet là gì", "createdAt": "2026-12-02T01:00:00Z"}, "history": [],
         "answer": {"text": REFUSAL, "createdAt": "2026-12-02T01:00:20Z", "escalationId": "present",
                    "sources": []},
         "traceLinkCandidates": 2, "trace": None},
        {"kind": "gold", "goldId": "g1", "courseId": "PRJ301", "question": "Vòng đời servlet?",
         "goldAnswer": "init, service, destroy", "status": "INDEXED"},
        {"kind": "summary", "turns": 2},
    ]
    jsonl.write(path, rows)


class BuildCandidatesTest(unittest.TestCase):
    def test_candidates_carry_no_personal_data_and_get_triage_tags(self):
        with tempfile.TemporaryDirectory() as tmp:
            raw, out = Path(tmp) / "raw.jsonl", Path(tmp) / "candidates"
            synthetic_export(raw)
            with contextlib.redirect_stdout(io.StringIO()):
                code = build_candidates.main(["--raw", str(raw), "--out", str(out), "--select", "10"])
            self.assertEqual(0, code)
            produced = "".join(p.read_text(encoding="utf-8") for p in out.rglob("*") if p.is_file())
            for leaked in ("Trần Thị Lan", "SE170001", "lan@fpt", '"u1"', '"c1"', "Lan (", "Lan "):
                self.assertNotIn(leaked, produced)
            cases = {c["source"] + ":" + c["observed"]["outcome"]: c
                     for c in jsonl.read(out / "candidates.all.jsonl") if c["observed"].get("outcome")}
            disputed = cases["trace:ANSWERED"]
            for tag in ("student_disputed", "verifier_not_covered", "verifier_flagged_sentences", "multi_turn"):
                self.assertIn(tag, disputed["tags"])
            self.assertIn("trace_ambiguous", cases["trace:REFUSED"]["tags"])
            self.assertEqual(3, len(jsonl.read(out / "candidates.selected.jsonl")))
            self.assertEqual(3, len(list((out / "review").glob("*.md"))))


class BackendLogTest(unittest.TestCase):
    def test_counts_calls_models_and_tokens_written_after_the_mark(self):
        from evalkit.backend import BackendLog
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "backend.log"
            path.write_text("LLM generation succeeded: operation=old, provider=a, model=m0, elapsedMs=1\n", encoding="utf-8")
            log = BackendLog(path)
            log.mark()
            with open(path, "a", encoding="utf-8") as handle:
                handle.write("LLM token usage: provider=groq, model=openai/gpt-oss-120b, inputTokens=3100, "
                             "outputTokens=900, promptChars=9800\n")
                handle.write("LLM generation succeeded: operation=worker-1-answer, provider=groq, "
                             "model=openai/gpt-oss-120b, elapsedMs=8000\n")
                handle.write("LLM token usage: provider=nv, model=nemotron, inputTokens=null, outputTokens=null, "
                             "promptChars=4000\n")
                handle.write("All eligible LLM providers failed: operation=utility, elapsedMs=9\n")
            calls = log.calls_since_mark()
            self.assertEqual(["worker-1-answer", "utility"], [c["operation"] for c in calls])
            self.assertEqual("openai/gpt-oss-120b", calls[0]["model"])
            self.assertEqual({"attempts": 2, "input_tokens": 3100, "output_tokens": 900}, log.usage_since_mark())


class FakeBackend(BaseHTTPRequestHandler):
    script = []
    seen = []

    def do_POST(self):  # noqa: N802
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        FakeBackend.seen.append((self.path, body))
        status, payload, headers = FakeBackend.script.pop(0) if FakeBackend.script else (200, {"answer": LESSON}, {})
        self.send_response(status)
        for key, value in headers.items():
            self.send_header(key, value)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(json.dumps(payload).encode("utf-8"))

    def log_message(self, *args):
        pass


class RunnerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), FakeBackend)
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()
        cls.base = f"http://127.0.0.1:{cls.server.server_address[1]}"

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()

    def setUp(self):
        FakeBackend.script, FakeBackend.seen = [], []
        self.tmp = tempfile.TemporaryDirectory()
        self.dir = Path(self.tmp.name)
        jsonl.write(self.dir / "cases.jsonl", [
            {"case_id": f"c{i}", "question": f"câu hỏi {i}", "course_id": "PRJ301", "class_id": None}
            for i in range(3)])
        self.budget = approved_budget(self.dir / "budget.json")

    def tearDown(self):
        self.tmp.cleanup()

    def run_cli(self, *extra, env_token=True):
        import os
        if env_token:
            os.environ["EVAL_STUDENT_TOKEN"] = "test-token"
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            return run_eval.main(["run", "--mode", "e2e", "--cases", str(self.dir / "cases.jsonl"),
                                  "--out", str(self.dir / "run"), "--budget", str(self.budget),
                                  "--base-url", self.base, *extra])

    def test_dry_run_sends_nothing(self):
        self.assertEqual(0, self.run_cli())
        self.assertEqual([], FakeBackend.seen)

    def test_live_run_records_outcomes_and_resumes(self):
        FakeBackend.script = [(200, {"answer": LESSON}, {}), (200, {"answer": REFUSAL, "escalated": True}, {}),
                              (500, {"error": "boom"}, {})]
        self.assertEqual(0, self.run_cli("--live"))
        rows = jsonl.read(self.dir / "run" / "results.jsonl")
        self.assertEqual([ANSWERED, REFUSED, ERROR], [r["outcome"] for r in rows])
        self.assertFalse(FakeBackend.seen[0][1]["persist"])
        FakeBackend.seen.clear()
        self.assertEqual(0, self.run_cli("--live"))
        self.assertEqual([], FakeBackend.seen)          # all three are done
        self.assertEqual(0, self.run_cli("--live", "--retry-errors"))
        self.assertEqual(1, len(FakeBackend.seen))     # only the ERROR case again

    def test_rate_limit_is_retried_once_then_stops_the_run(self):
        FakeBackend.script = [(429, {}, {"Retry-After": "1"}), (200, {"answer": LESSON}, {}),
                              (429, {}, {"Retry-After": "1"}), (429, {}, {"Retry-After": "1"})]
        self.assertEqual(3, self.run_cli("--live"))
        rows = jsonl.read(self.dir / "run" / "results.jsonl")
        self.assertEqual(1, len(rows))
        self.assertEqual(4, len(FakeBackend.seen))

    def test_unapproved_budget_public_host_or_missing_token_are_refused(self):
        Path(self.budget).write_text((ROOT / "budget.example.json").read_text(encoding="utf-8"), encoding="utf-8")
        self.assertEqual(2, self.run_cli("--live"))
        self.assertEqual([], FakeBackend.seen)
        with self.assertRaises(HostNotAllowed):
            check_host("https://ai-tutor.up.railway.app")
        self.assertEqual("staging.example", check_host("https://staging.example", ("staging.example",)))


if __name__ == "__main__":
    unittest.main()
