package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.AnswerStatus;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.TurnPipelineTrace;
import com.ragapi.dto.UnderstandingCheckPayload;
import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.answer.grounding.verification.VerdictStubs;
import com.ragapi.harness.context.CompiledPrompt;
import com.ragapi.harness.context.ContextCompiler;
import com.ragapi.harness.context.ContextOverflowException;
import com.ragapi.harness.context.ContextPack;
import com.ragapi.harness.context.ContextUnit;
import com.ragapi.harness.context.ModelTokenCounters;
import com.ragapi.harness.context.PromptBudget;
import com.ragapi.harness.context.TokenCounter;
import com.ragapi.harness.gateway.CourseAnswerModelGateway;
import com.ragapi.harness.gateway.LlmCall;
import com.ragapi.harness.gateway.LlmReply;
import com.ragapi.harness.gateway.LlmRole;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.turn.ObservedError;
import com.ragapi.harness.turn.PendingItem;
import com.ragapi.harness.turn.TurnPlan;
import com.ragapi.harness.turn.TutorAction;
import com.ragapi.harness.turn.TutorTurnPipelineSettings;
import com.ragapi.harness.util.GroundingPromptRules;
import com.ragapi.harness.util.StudentFacingMessages;
import com.ragapi.harness.util.UnderstandingCheckExtractor;
import com.ragapi.service.chat.ChatGenerationGate;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A planned turn through the real stage service with the turn pipeline switched on: W1 writes from the
 * compiled context, W3 checks the answer and its probe, and only checked text comes back. The model is
 * a script that renders every call from its immutable source, as the provider layer does, so the
 * prompt each test inspects is the one a provider would receive. No real provider is called.
 */
class TurnAnswerPipelineTest {

    private static final String E1 = "The continue statement skips the rest of the current iteration of a loop "
            + "and moves on to the next iteration. In a while loop, control goes back to the loop condition.";
    private static final String E2 = "The break statement ends the loop at once, and the statements after the "
            + "loop run next. Inside nested loops, break ends only the innermost loop.";
    private static final String QUESTION = "Lệnh continue trong vòng lặp while hoạt động thế nào?";

    private static final String LESSON = """
            ## Lệnh continue

            Lệnh continue bỏ qua phần còn lại của lần lặp hiện tại và chuyển sang lần lặp tiếp theo của vòng lặp.

            Trong vòng lặp while, sau lệnh continue chương trình quay lại kiểm tra điều kiện của vòng lặp.""";
    private static final String PROBE = """
            ## Kiểm tra hiểu

            Q1. Khi gặp lệnh continue trong vòng lặp while, chương trình làm gì tiếp theo?
            A. Kết thúc vòng lặp ngay lập tức
            B. Quay lại kiểm tra điều kiện của vòng lặp
            C. Chạy các lệnh nằm sau vòng lặp
            D. Dừng chương trình
            Đáp án đúng: B
            Giải thích: Lệnh continue bỏ qua phần còn lại của lần lặp và quay lại kiểm tra điều kiện.""";

    private static final ObservedError CHOSE_BREAK = new ObservedError("attempt-9", "msg-7", 1, "A", "B",
            "Kết thúc vòng lặp ngay lập tức", "Quay lại kiểm tra điều kiện của vòng lặp", "lệnh continue");
    private static final PendingItem PENDING_PROBE = new PendingItem(PendingItem.Kind.PROBE, "msg-7#1", "msg-7", 1,
            "lệnh continue", 3L);

    // ---- actions that must not be forced into a lesson ----

    @Test
    void aHintIsAShortNudgeCheckedUnitByUnitAndNeverShared() {
        String hint = """
                Gợi ý: hãy để ý xem sau lệnh continue, phần còn lại của lần lặp hiện tại có còn được chạy không.

                Vậy trong vòng lặp while, chương trình sẽ quay lại đâu sau lệnh continue?""";
        ScriptedModel model = new ScriptedModel(roomy(), hint);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.HINT, PENDING_PROBE, null, false, true);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        assertTrue(answer.getAnswer().contains("quay lại đâu sau lệnh continue?"), answer.getAnswer());
        assertFalse(answer.getAnswer().contains("Kiểm tra hiểu"), "a hint asks no quiz");
        Sent writer = model.only(LlmRole.WRITER);
        assertEquals("writer.hint", writer.call().operation());
        assertEquals(896, writer.call().completionTokens());
        assertEquals("turn-1", writer.call().turnId());
        assertEquals(4L, writer.call().stateVersion());
        assertNotNull(writer.call().deadline());
        assertTrue(writer.prompt().text().contains("The student is responding to the"),
                "the pending item reaches the prompt");
        assertFalse(writer.prompt().text().contains("TEACH FIRST"), "a hint is not told to teach a lesson first");
        Sent review = model.only(LlmRole.REVIEWER);
        assertFalse(review.prompt().text().contains(GroundingPromptRules.COVERAGE_INSTRUCTION),
                "a hint is judged unit by unit, not on whether it covers a whole lesson");
        assertEquals("DELIVERED", answer.getTurnTrace().verification());
        verify(harness.cache, never()).storePlannedRagAnswerAsync(anyString(), any(), anyString(), any(), any());
    }

    @Test
    void checkingAnAttemptGivesAVerdictWithoutALesson() {
        String attempt = "Em nghĩ continue bỏ qua phần còn lại của lần lặp rồi quay lại kiểm tra điều kiện, đúng không ạ?";
        String verdict = """
                **Kết quả:** Đúng

                Bạn đã trả lời rằng continue bỏ qua phần còn lại của lần lặp hiện tại, đúng như tài liệu mô tả.

                Trong vòng lặp while, sau lệnh continue chương trình quay lại kiểm tra điều kiện của vòng lặp.""";
        ScriptedModel model = new ScriptedModel(roomy(), verdict);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.CHECK_ATTEMPT, PENDING_PROBE, null, false, false);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(attempt, plan), E1, E2));

        assertTrue(answer.getAnswer().contains("Kết quả:** Đúng"), answer.getAnswer());
        Sent writer = model.only(LlmRole.WRITER);
        assertEquals("writer.check_attempt", writer.call().operation());
        assertEquals(1280, writer.call().completionTokens());
        assertTrue(writer.prompt().text().contains(attempt), "the student's own attempt is in the prompt");
        assertEquals(1, model.sent(LlmRole.REVIEWER).size());
        assertEquals(0, answer.getTurnTrace().repairs());
    }

    // ---- lesson-shaped actions: one probe, checked in the same call ----

    @Test
    void anExplanationAndItsProbeAreCheckedInOneCallAndTheProbeReachesTheStudentsQuizView() {
        ScriptedModel model = new ScriptedModel(roomy(), LESSON + "\n\n" + PROBE);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.EXPLAIN, null, null, true, true);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        Sent review = model.only(LlmRole.REVIEWER);
        assertTrue(review.prompt().text().contains("Quay lại kiểm tra điều kiện của vòng lặp"),
                "the probe is in the same check as the answer");
        assertTrue(review.prompt().text().contains(GroundingPromptRules.COVERAGE_INSTRUCTION));
        UnderstandingCheckPayload probe = UnderstandingCheckExtractor.extract(answer.getAnswer());
        assertNotNull(probe, "the student's quiz view must still find the check question: " + answer.getAnswer());
        assertTrue(probe.getQuestion().contains("Khi gặp lệnh continue"), probe.getQuestion());
        assertEquals("B", probe.getCorrectKey());
        TurnPipelineTrace trace = answer.getTurnTrace();
        assertTrue(trace.probeDelivered());
        assertFalse(trace.probeDropped());
        assertEquals(1, trace.writerCalls());
        verify(harness.cache).storePlannedRagAnswerAsync(eq("PFP191"), eq("PFP191-01"), eq(QUESTION), eq(answer),
                eq(plan));
    }

    @Test
    void aProbeTheCheckRejectsIsDroppedAndTheCheckedAnswerIsKept() {
        ScriptedModel model = new ScriptedModel(roomy(), LESSON + "\n\n" + PROBE);
        model.reviewer = rejecting("Khi gặp lệnh continue");
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.EXPLAIN, null, null, true, true);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        assertTrue(answer.getAnswer().contains("bỏ qua phần còn lại của lần lặp hiện tại"), answer.getAnswer());
        assertFalse(answer.getAnswer().contains("Khi gặp lệnh continue"), "an unchecked probe never reaches the student");
        assertFalse(answer.getAnswer().contains("Kiểm tra hiểu"));
        assertTrue(answer.getTurnTrace().probeDropped());
        assertEquals(1, model.sent(LlmRole.WRITER).size(), "a rejected probe alone does not cost a repair");
    }

    // ---- re-teaching after an observed error, and the one repair ----

    @Test
    void aReteachThatIgnoresTheObservedErrorGetsOneRepairAndOnlyTheRepairIsChecked() {
        String ignoresError = LESSON;
        String namesError = """
                ## Vì sao A chưa đúng

                Bạn đã chọn A (kết thúc vòng lặp ngay lập tức), nhưng đáp án đúng là B (quay lại kiểm tra điều kiện của vòng lặp). Kết thúc vòng lặp ngay lập tức là việc của lệnh break.

                """ + LESSON;
        ScriptedModel model = new ScriptedModel(roomy(), ignoresError, namesError);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.RETEACH, PENDING_PROBE, CHOSE_BREAK, true, true);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        List<Sent> writers = model.sent(LlmRole.WRITER);
        assertEquals(2, writers.size());
        assertEquals("writer.reteach", writers.get(0).call().operation());
        assertEquals("writer.repair", writers.get(1).call().operation());
        String repairPrompt = writers.get(1).prompt().text();
        assertTrue(repairPrompt.contains("REPAIR (one chance)"), repairPrompt);
        assertTrue(repairPrompt.contains("Observed error: on check question 1 the student chose A"));
        for (Sent writer : writers) {
            String prompt = writer.prompt().text();
            assertTrue(prompt.contains("EXAMPLES COME FROM THE MATERIAL ONLY"), "source-only example rule");
            assertFalse(prompt.contains("PARAPHRASED") || prompt.contains("new wording"),
                    "no instruction to invent example values the check would then reject");
        }
        Sent review = model.only(LlmRole.REVIEWER);
        assertTrue(review.prompt().text().contains("Bạn đã chọn A"), "only the repaired answer is checked");
        assertTrue(answer.getAnswer().contains("Bạn đã chọn A"), answer.getAnswer());
        assertEquals(1, answer.getTurnTrace().repairs());
        assertEquals("reteach-ignores-error", answer.getTurnTrace().rejectedRule());
        verify(harness.cache, never()).storePlannedRagAnswerAsync(anyString(), any(), anyString(), any(), any());
    }

    @Test
    void aSecondBrokenAnswerIsRefusedWithoutBeingCheckedOrDelivered() {
        ScriptedModel model = new ScriptedModel(roomy(), LESSON, LESSON);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.RETEACH, PENDING_PROBE, CHOSE_BREAK, true, false);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        assertEquals(2, model.sent(LlmRole.WRITER).size(), "one answer and exactly one repair");
        assertTrue(model.sent(LlmRole.REVIEWER).isEmpty());
        assertEquals(StudentFacingMessages.GENERATION_BUSY, answer.getAnswer());
        assertEquals(AnswerStatus.GENERATION_UNAVAILABLE, answer.getAnswerStatus());
        assertEquals("REFUSED", answer.getTurnTrace().verification());
    }

    @Test
    void whenTheCheckRemovesTheWholeBodyTheRepairIsCheckedAgainFromTheStart() {
        String wrong = """
                ## Lệnh continue

                Lệnh continue làm vòng lặp dừng hẳn và chương trình thoát ra ngoài vòng lặp.

                Sau lệnh continue, các lệnh phía sau vòng lặp được chạy ngay.""";
        ScriptedModel model = new ScriptedModel(roomy(), wrong, LESSON);
        model.reviewer = rejecting("dừng hẳn", "phía sau vòng lặp");
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.EXPLAIN, null, null, false, true);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        List<Sent> writers = model.sent(LlmRole.WRITER);
        assertEquals(2, writers.size());
        assertTrue(writers.get(1).prompt().text().contains("removed these statements"),
                "the repair is told what the check removed");
        List<Sent> reviews = model.sent(LlmRole.REVIEWER);
        assertEquals(2, reviews.size(), "the repaired answer is checked again, from the start");
        String secondCheck = between(reviews.get(1).prompt().text(), "<tutor_content>", "</tutor_content>");
        assertTrue(secondCheck.contains("bỏ qua phần còn lại"));
        assertFalse(secondCheck.contains("dừng hẳn"));
        assertFalse(answer.getAnswer().contains("dừng hẳn"), "removed statements never reach the student");
        assertTrue(answer.getAnswer().contains("bỏ qua phần còn lại của lần lặp hiện tại"));
        assertEquals("DELIVERED", answer.getTurnTrace().verification());
        assertEquals(1, answer.getTurnTrace().repairs());
    }

    // ---- budget, deadline and cancellation ----

    @Test
    void protectedContextOverTheBudgetIsNeverSentShortened() {
        ScriptedModel model = new ScriptedModel(new PromptBudget(400, ModelTokenCounters.o200k(96)), LESSON);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.EXPLAIN, null, null, true, true);

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), E1, E2));

        assertEquals(1, model.calls.size(), "the writer call was made");
        assertTrue(model.sent.isEmpty(), "but nothing was sent: the protected parts do not fit");
        assertEquals(AnswerStatus.GENERATION_UNAVAILABLE, answer.getAnswerStatus());
        assertEquals("OVERFLOW", answer.getTurnTrace().verification());
    }

    @Test
    void aTurnPastItsDeadlineMakesNoModelCall() {
        ScriptedModel model = new ScriptedModel(roomy(), LESSON);
        Harness harness = harness(model);
        TurnPlan plan = plan(TutorAction.EXPLAIN, null, null, true, true);
        long startedLongAgo = System.nanoTime() - Duration.ofSeconds(200).toNanos();

        CourseRagAnswer answer = harness.stage.generate(prepared(request(QUESTION, plan), startedLongAgo, E1, E2));

        assertTrue(model.calls.isEmpty());
        assertEquals(StudentFacingMessages.GENERATION_BUSY, answer.getAnswer());
        assertEquals("DEADLINE", answer.getTurnTrace().verification());
    }

    @Test
    void aStoppedTurnEndsBeforeAnyModelCall() {
        ScriptedModel model = new ScriptedModel(roomy(), LESSON);
        Harness harness = harness(model);
        doThrow(new ChatGenerationGate.GenerationCancelledException("turn-1"))
                .when(harness.orchestrator).checkCancellation();
        TurnPlan plan = plan(TutorAction.EXPLAIN, null, null, true, true);

        assertThrows(ChatGenerationGate.GenerationCancelledException.class,
                () -> harness.stage.generate(prepared(request(QUESTION, plan), E1, E2)));
        assertTrue(model.calls.isEmpty());
    }

    // ---- the prompt actually sent: long Vietnamese turn, English material, learner state ----

    @Test
    void aLongVietnameseTurnWithEnglishMaterialKeepsEveryProtectedPartInThePromptSent() {
        String question = "Em đã chọn đáp án A vì em nghĩ lệnh continue cũng giống như lệnh break, tức là thoát khỏi "
                + "vòng lặp. ".repeat(1) + "Thầy cô có thể giải thích lại cho em vì sao đáp án đó sai không, "
                + "và trong vòng lặp while thì sau continue chương trình chạy tiếp ở đâu? ".repeat(6)
                + "Em cũng muốn biết khi nào nên dùng continue thay vì viết lệnh if bao quanh phần còn lại.";
        List<String> passages = new ArrayList<>(List.of(E1, E2));
        for (int index = 3; index <= 9; index++) {
            passages.add(("Passage " + index + " of the textbook describes loop statement " + index
                    + " with its own rules, conditions and exceptions for while and for loops. ").repeat(6).strip());
        }
        String memory = """
                - Repeated misconceptions: nhầm continue với break (2 lần)
                - Preferred pace: chậm, từng bước nhỏ
                - Recent session history:
                """ + "  Sinh viên hỏi về vòng lặp for và range, tutor đã giải thích bằng ví dụ trong tài liệu.\n".repeat(30)
                + "- Recent understanding-check results:\n  Câu 1 về continue: chọn A, đáp án đúng B.\n";
        TurnPlan plan = new TurnPlan("turn-1", TutorAction.RETEACH, "lệnh continue", "Phân biệt continue với break",
                "WORKED_EXAMPLE", "Dùng đúng ví dụ trong tài liệu, đi từng bước.", null,
                "Hỏi lại một câu kiểm tra ngắn", PENDING_PROBE, CHOSE_BREAK, TurnPlan.AwaitStudent.ANSWER_PROBE,
                true, false, false, false, 4L, "rules", List.of("observed-error"));
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question(question).courseId("PFP191").classId("PFP191-01").teachingMode("EXPLAIN_CONCEPT")
                .learnerMemoryContext(memory).turnPlan(plan).build();
        CourseAnswerPreparation prepared = prepared(request, System.nanoTime(), passages.toArray(String[]::new));
        ContextPack pack = new TurnContextAssembler(new CourseAnswerPromptSections())
                .assemble(prepared, plan, question, false, true, null);
        TokenCounter o200k = ModelTokenCounters.o200k(96);
        int full = ContextCompiler.compile(pack, new PromptBudget(1_000_000, o200k)).tokens();
        int protectedTokens = assertThrows(ContextOverflowException.class,
                () -> ContextCompiler.compile(pack, new PromptBudget(50, o200k))).protectedTokens();
        assertTrue(protectedTokens < full, "the fixture must have optional parts to drop");
        String namesError = """
                ## Vì sao A chưa đúng

                Bạn đã chọn A (kết thúc vòng lặp ngay lập tức), nhưng đáp án đúng là B (quay lại kiểm tra điều kiện của vòng lặp).

                """ + LESSON;
        ScriptedModel model = new ScriptedModel(new PromptBudget(protectedTokens + (full - protectedTokens) / 3, o200k),
                namesError);

        harness(model).stage.generate(prepared);

        Sent writer = model.sent(LlmRole.WRITER).get(0);
        String sent = writer.prompt().text();
        assertTrue(sent.contains(question), "the whole question, not a cut");
        assertTrue(sent.contains("Action for this turn: RETEACH"));
        assertTrue(sent.contains("Dùng đúng ví dụ trong tài liệu, đi từng bước."), "the approved strategy");
        assertTrue(sent.contains("The student is responding to the"), "the pending item");
        assertTrue(sent.contains("the student chose A (\"Kết thúc vòng lặp ngay lập tức\")"), "the observed error");
        assertTrue(sent.contains("nhầm continue với break"), "the misconception being handled");
        assertTrue(sent.contains(E1), "the minimal evidence, whole");
        assertTrue(sent.contains("EXAMPLES COME FROM THE MATERIAL ONLY"));
        List<String> dropped = writer.prompt().droppedUnitIds();
        assertFalse(dropped.isEmpty(), "the budget forced optional parts out");
        List<String> protectedIds = pack.units().stream().filter(ContextUnit::isProtected).map(ContextUnit::id).toList();
        assertTrue(protectedIds.contains("plan:observed-error") && protectedIds.contains("user:question"));
        for (String id : dropped) {
            assertFalse(protectedIds.contains(id), "only optional parts may be dropped, not " + id);
        }
        assertTrue(dropped.stream().anyMatch(id -> id.startsWith("history:")), "old history goes first: " + dropped);
        for (String passage : passages) {
            String opening = passage.substring(0, 60);
            assertTrue(!sent.contains(opening) || sent.contains(passage), "a passage is sent whole or not at all");
        }
        // A provider with another tokenizer and a larger window renders the same source again from the original.
        TokenCounter chars = TokenCounter.charRatio(3.0);
        int roomForAll = ContextCompiler.compile(pack, new PromptBudget(1_000_000, chars)).tokens();
        CompiledPrompt larger = writer.call().source().render(new PromptBudget(roomForAll, chars));
        assertTrue(larger.droppedUnitIds().isEmpty(), "nothing the first provider dropped stays dropped");
        for (String passage : passages) {
            assertTrue(larger.text().contains(passage));
        }
    }

    // ---- fixture ----

    private record Harness(CourseAnswerGenerationStageService stage, CanonicalTutorAnswerCacheService cache,
                           AiWorkerOrchestrator orchestrator) {
    }

    private record Sent(LlmCall call, CompiledPrompt prompt) {
    }

    /** Renders every call from its source for one provider budget, then replies from a script. */
    private static final class ScriptedModel implements CourseAnswerModelGateway {
        private final PromptBudget budget;
        private final Deque<String> writerReplies = new ArrayDeque<>();
        private Function<String, String> reviewer = VerdictStubs::allSupportedJson;
        private final List<LlmCall> calls = new ArrayList<>();
        private final List<Sent> sent = new ArrayList<>();

        ScriptedModel(PromptBudget budget, String... writerReplies) {
            this.budget = budget;
            this.writerReplies.addAll(List.of(writerReplies));
        }

        @Override
        public LlmReply call(LlmCall call) {
            calls.add(call);
            CompiledPrompt prompt = call.source().render(budget);
            sent.add(new Sent(call, prompt));
            String text = switch (call.role()) {
                case WRITER -> {
                    String reply = writerReplies.poll();
                    if (reply == null) {
                        throw new AssertionError("more writer calls than scripted replies");
                    }
                    yield reply;
                }
                case REVIEWER -> reviewer.apply(prompt.text());
                default -> throw new AssertionError("unexpected " + call.role() + " call " + call.operation());
            };
            return new LlmReply(text, "test-provider", "test-model", "test:group", prompt, 1, null, null, 1L);
        }

        List<Sent> sent(LlmRole role) {
            return sent.stream().filter(entry -> entry.call().role() == role).toList();
        }

        Sent only(LlmRole role) {
            List<Sent> matching = sent(role);
            assertEquals(1, matching.size(), "expected exactly one " + role + " call");
            return matching.get(0);
        }

        @Override
        public String generate(String prompt, String userMessage) {
            throw new AssertionError("a planned turn must not use the previous path");
        }

        @Override
        public String generateQualityFallback(String prompt, String userMessage) {
            throw new AssertionError("a planned turn must not use the previous path");
        }

        @Override
        public String generateWorker1(String prompt, String userMessage) {
            throw new AssertionError("a planned turn must not use the previous path");
        }

        @Override
        public String generateUtility(String prompt) {
            throw new AssertionError("no utility call is expected");
        }

        @Override
        public String generateGroundedUtility(String prompt) {
            throw new AssertionError("no quiz or deep-study call is expected");
        }

        @Override
        public boolean isOllamaOnlyActive() {
            return false;
        }
    }

    private static PromptBudget roomy() {
        return new PromptBudget(60_000, ModelTokenCounters.o200k(96));
    }

    private static Harness harness(ScriptedModel model) {
        CourseAnswerGenerationService generation = new CourseAnswerGenerationService(model);
        CanonicalTutorAnswerCacheService cache = mock(CanonicalTutorAnswerCacheService.class);
        AiWorkerOrchestrator orchestrator = inlineWorkerOrchestrator();
        CourseAnswerGenerationStageService stage = new CourseAnswerGenerationStageService(generation,
                new CourseAnswerPromptSections(), mock(CourseAnswerEvidenceService.class), cache,
                new CourseAnswerResultService(), mock(AiWorkerTraceService.class), orchestrator);
        stage.setTurnPipelineSettings(new TutorTurnPipelineSettings(true, 170, 1, false));
        return new Harness(stage, cache, orchestrator);
    }

    private static AiWorkerOrchestrator inlineWorkerOrchestrator() {
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        when(orchestrator.executeParallel(anyMap(), any(Duration.class))).thenAnswer(invocation -> {
            Map<String, Supplier<String>> workers = invocation.getArgument(0);
            Map<String, AiWorkerResult<String>> results = new LinkedHashMap<>();
            workers.forEach((id, task) -> {
                try {
                    results.put(id, AiWorkerResult.success(task.get(), 0L));
                } catch (RuntimeException failure) {
                    results.put(id, AiWorkerResult.failed(failure.getClass().getSimpleName(), 0L));
                }
            });
            return results;
        });
        return orchestrator;
    }

    private static TurnPlan plan(TutorAction action, PendingItem respondsTo, ObservedError error, boolean probe,
                                 boolean shareable) {
        return new TurnPlan("turn-1", action, "lệnh continue", "Hiểu lệnh continue", null, null, null, null,
                respondsTo, error, probe ? TurnPlan.AwaitStudent.ANSWER_PROBE : TurnPlan.AwaitStudent.NONE,
                probe, false, false, shareable, 4L, "rules", List.of("test"));
    }

    private static CourseAnswerRequest request(String question, TurnPlan plan) {
        return CourseAnswerRequest.builder()
                .question(question)
                .courseId("PFP191")
                .classId("PFP191-01")
                .teachingMode("EXPLAIN_CONCEPT")
                .turnPlan(plan)
                .build();
    }

    private static CourseAnswerPreparation prepared(CourseAnswerRequest request, String... passages) {
        return prepared(request, System.nanoTime(), passages);
    }

    private static CourseAnswerPreparation prepared(CourseAnswerRequest request, long startedNanos,
                                                    String... passages) {
        List<RetrievedCourseChunk> chunks = new ArrayList<>();
        for (int index = 0; index < passages.length; index++) {
            chunks.add(new RetrievedCourseChunk(passages[index], 0.9 - index * 0.01, "material-1", "PFP191",
                    "PFP191-01", null, "COURSE", "TEXTBOOK", "doc-1", "ch-4", "Loops", "s-" + index, "Loop control",
                    "chunk-" + index, index, "TEXT"));
        }
        return new CourseAnswerPreparation(request, startedNanos, request.question(), request.courseId(),
                request.question(), chunks, String.join("\n", passages), Map.of(), "COURSE_MATERIAL",
                List.of("Python textbook"), 0.9, true, false, false, null);
    }

    /** Every unit supported, except those whose text contains one of the fragments. */
    private static Function<String, String> rejecting(String... fragments) {
        return prompt -> {
            String json = VerdictStubs.allSupportedJson(prompt);
            String content = between(prompt, "<tutor_content>", "</tutor_content>");
            Matcher label = Pattern.compile("(?m)^\\[(C\\d+)\\] ").matcher(content);
            List<String> ids = new ArrayList<>();
            List<Integer> starts = new ArrayList<>();
            while (label.find()) {
                ids.add(label.group(1));
                starts.add(label.start());
            }
            for (int index = 0; index < ids.size(); index++) {
                String text = content.substring(starts.get(index),
                        index + 1 < ids.size() ? starts.get(index + 1) : content.length());
                for (String fragment : fragments) {
                    if (text.contains(fragment)) {
                        json = json.replaceFirst("\"" + ids.get(index) + "\":\"S[^\"]*\"",
                                "\"" + ids.get(index) + "\":\"U\"");
                    }
                }
            }
            return json;
        };
    }

    private static String between(String text, String open, String close) {
        int start = text.indexOf(open);
        int end = text.indexOf(close, Math.max(0, start));
        assertTrue(start >= 0 && end > start, "missing " + open);
        return text.substring(start + open.length(), end);
    }
}
