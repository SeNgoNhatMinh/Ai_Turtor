package com.ragapi.harness.turn;

import com.ragapi.repository.AiMessageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * One conversation, turn by turn, through the rule planner and the versioned learner state, as
 * {@code TutorQueryTurn} drives them: a wrong answer, a hint, an attempt, a topic switch and a return,
 * and a question the material cannot answer. The answers are fixed text; what is checked is which
 * action each turn gets, what it responds to, whether it may be shared, and what the state keeps.
 * Teaching quality is not measured here.
 */
class TutorDialogueScenarioTest {

    private static final Instant T0 = Instant.parse("2026-12-13T08:00:00Z");
    private static final String CONVERSATION = "conv-1";
    private static final String TEACHER_LEVEL = "HIGH_SUPPORT";

    private final LearnerTurnStateService states = new LearnerTurnStateService(new InMemoryLearnerTurnStateRepository(),
            mock(AiMessageRepository.class), mock(MongoTemplate.class), TutorTurnPipelineSettings.enabledForTest(),
            Clock.fixed(T0, ZoneOffset.UTC));
    private final TurnPlanner planner = TurnPlanner.rulesOnly();
    private int turn;

    @Test
    void wrongAnswerHintAttemptTopicSwitchReturnAndMissingEvidence() {
        // A first question: explained, shareable with classmates, one probe left open.
        TurnPlan explain = plan("Giải thích lệnh continue trong vòng lặp while", false);
        assertEquals(TutorAction.EXPLAIN, explain.action());
        assertTrue(explain.shareable());
        assertTrue(explain.probeAllowed());
        LearnerTurnState state = deliver(explain, "msg-1", lesson("Lệnh continue") + probe("Sau continue, vòng while làm gì?"));
        assertEquals("msg-1#1", state.pendingItem().itemId());

        // A wrong pick in the quiz view; the retried submit is recorded once.
        AnswerEvent wrong = new AnswerEvent(CONVERSATION, "msg-1", 1, "attempt-1", false, "A", "B",
                "Kết thúc vòng lặp ngay lập tức", "Quay lại kiểm tra điều kiện", "lệnh continue");
        assertEquals(TurnStateWrite.Status.APPLIED, states.recordAnswer(wrong).status());
        assertEquals(TurnStateWrite.Status.DUPLICATE, states.recordAnswer(wrong).status());
        state = states.load(CONVERSATION);
        assertFalse(state.hasPending(), "the answered probe is closed");
        assertEquals("A", state.lastObservedError().selectedKey());

        // The remediation turn re-teaches that exact error and never reads or fills the shared cache.
        TurnPlan reteach = planner.plan(input("Ôn lại sau câu trả lời chưa đúng. Câu vừa làm: Sau continue, vòng while làm gì?",
                false).understandingRemediation(true).build());
        assertEquals(TutorAction.RETEACH, reteach.action());
        assertEquals("attempt-1", reteach.observedError().attemptId());
        assertEquals("lệnh continue", reteach.targetConcept());
        assertFalse(reteach.shareable());
        state = deliver(reteach, "msg-2", lesson("Vì sao A chưa đúng") + probe("Lệnh nào kết thúc vòng lặp ngay?"));
        assertNull(state.lastObservedError(), "the re-taught error is consumed");
        assertEquals("msg-2#1", state.pendingItem().itemId());

        // Stuck on the new probe: a hint about that item; a strategy is not credited for a hint.
        TurnPlan hint = plan("Cho em gợi ý với, em bí quá", true);
        assertEquals(TutorAction.HINT, hint.action());
        assertEquals("msg-2#1", hint.respondsTo().itemId());
        assertFalse(hint.shareable());
        assertNull(hint.strategyCode());
        assertFalse(hint.probeAllowed(), "a hint asks no new quiz");
        state = deliver(hint, "msg-3", "Gợi ý: lệnh nào làm vòng lặp dừng hẳn, không quay lại điều kiện?");
        assertEquals(1, state.hintLevel());
        assertEquals("msg-2#1", state.pendingItem().itemId(), "the item stays open until it is answered");

        // The answer typed in chat is checked against that item, which then closes.
        TurnPlan check = plan("Em chọn B", false);
        assertEquals(TutorAction.CHECK_ATTEMPT, check.action());
        assertEquals("msg-2#1", check.respondsTo().itemId());
        state = deliver(check, "msg-4", "**Kết quả:** Đúng\n\nBạn đã chọn B, đúng như tài liệu mô tả về lệnh break.");
        assertFalse(state.hasPending());
        assertEquals(0, state.hintLevel());
        // Progress never moves the teacher's support level.
        for (TurnPlan plan : new TurnPlan[]{explain, reteach, hint, check}) {
            assertEquals("HIGH", plan.supportLevel());
        }

        // A new topic leaves a probe open; switching topic keeps that turn personal and the probe open.
        state = deliver(plan("Giải thích lệnh break", false), "msg-5",
                lesson("Lệnh break") + probe("break trong hai vòng lặp lồng nhau kết thúc vòng nào?"));
        assertEquals("msg-5#1", state.pendingItem().itemId());
        TurnPlan switched = plan("Còn vòng lặp for với range thì dùng thế nào?", false);
        assertEquals(TutorAction.EXPLAIN, switched.action());
        assertFalse(switched.shareable(), "an open probe keeps the turn out of the shared answers");
        assertTrue(switched.reasons().contains("not-shared:learner-state"));
        state = deliver(switched, "msg-6", lesson("Vòng lặp for"));
        assertEquals("msg-5#1", state.pendingItem().itemId());

        // Coming back to it: the attempt is checked against the break probe, not the for-loop turn.
        TurnPlan back = plan("Quay lại câu break: đáp án là C", false);
        assertEquals(TutorAction.CHECK_ATTEMPT, back.action());
        assertEquals("msg-5#1", back.respondsTo().itemId());
        state = deliver(back, "msg-7", "**Kết quả:** Chưa đúng\n\nBạn đã chọn C, nhưng break chỉ kết thúc vòng lặp trong cùng.");
        assertFalse(state.hasPending());

        // The material does not cover the next question: nothing reaches the student, nothing is asked,
        // and the chosen strategy is neither shown nor credited.
        LearnerTurnState before = state;
        TurnPlan uncovered = plan("Giải thích decorator trong Python", true);
        assertEquals("WORKED_EXAMPLE", uncovered.strategyCode());
        StrategyTrace refused = StrategyTrace.of(uncovered.strategyCode(), true, false, null);
        assertFalse(refused.showToStudent());
        state = record(uncovered, "msg-8", false, null, refused);
        assertEquals(before.openItems(), state.openItems());
        assertEquals(before.turnCount(), state.turnCount(), "a turn that delivered nothing does not count as taught");
        assertEquals(before.lastAction(), state.lastAction());
    }

    @Test
    void anUnansweredProbeStopsCountingAfterThreeTurnsOnOtherThings() {
        deliver(plan("Giải thích lệnh continue", false), "msg-1", lesson("Lệnh continue") + probe("Sau continue thì sao?"));
        deliver(plan("Vòng lặp for là gì?", false), "msg-2", lesson("Vòng lặp for"));
        deliver(plan("Hàm range dùng thế nào?", false), "msg-3", lesson("Hàm range"));
        LearnerTurnState state = deliver(plan("Danh sách trong Python là gì?", false), "msg-4", lesson("Danh sách"));

        assertFalse(state.hasPending(), "a probe nobody came back to is not pending forever");
        TurnPlan later = plan("Em chọn B", false);
        assertFalse(later.action() == TutorAction.CHECK_ATTEMPT && later.respondsTo() != null,
                "a late letter is not graded against an expired item");
    }

    // ---- fixture ----

    private TurnPlan plan(String question, boolean withStrategy) {
        return planner.plan(input(question, withStrategy).build());
    }

    private TurnPlannerInput.TurnPlannerInputBuilder input(String question, boolean withStrategy) {
        turn++;
        return TurnPlannerInput.builder()
                .turnId("turn-" + turn)
                .question(question)
                .teachingMode("EXPLAIN_CONCEPT")
                .persistTurn(true)
                .standaloneShareable(true)
                .supportLevel(TEACHER_LEVEL)
                .strategyCode(withStrategy ? "WORKED_EXAMPLE" : null)
                .strategyInstruction(withStrategy ? "Đi từng bước theo ví dụ trong tài liệu." : null)
                .learnerState(states.load(CONVERSATION));
    }

    private LearnerTurnState deliver(TurnPlan plan, String messageId, String answer) {
        return record(plan, messageId, true, answer, StrategyTrace.of(plan.strategyCode(), true, true, answer));
    }

    private LearnerTurnState record(TurnPlan plan, String messageId, boolean delivered, String answer,
                                    StrategyTrace strategy) {
        TurnStateWrite write = states.applyTurn(TurnOutcome.of(plan, T0.plusSeconds(turn), CONVERSATION, messageId,
                delivered, answer, strategy));
        assertTrue(write.stored(), "turn " + plan.turnId() + " was not stored: " + write.status());
        return write.state();
    }

    private static String lesson(String title) {
        return "## " + title + "\n\n" + title + " được giải thích theo đúng đoạn tài liệu của chương vòng lặp.";
    }

    private static String probe(String question) {
        return """


                ## Kiểm tra hiểu

                Q1. %s
                A. Kết thúc vòng lặp ngay lập tức
                B. Quay lại kiểm tra điều kiện của vòng lặp
                C. Chạy các lệnh nằm sau vòng lặp
                D. Dừng chương trình
                Đáp án đúng: B
                Giải thích: Theo tài liệu, đây là cách vòng lặp xử lý lệnh này.""".formatted(question);
    }
}
