package com.ragapi.harness.turn;

import com.ragapi.harness.behavior.plan.StudentLearningContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TurnPlannerTest {

    private static final String STRATEGY_BLOCK = "PRIMARY TEACHING STRATEGY FOR THIS ANSWER\nApply STEP_BY_STEP.";
    private final TurnPlanner planner = TurnPlanner.rulesOnly();

    private static PendingItem probe(String messageId) {
        return new PendingItem(PendingItem.Kind.PROBE, PendingItem.itemId(messageId, 1), messageId, 1,
                "Khóa ngoại tham chiếu gì?", 4L);
    }

    private static LearnerTurnState withPending(PendingItem item, int hintLevel) {
        return new LearnerTurnState("conv-1", 4L, "turn-3", 3L, null, TutorAction.EXPLAIN, "Khóa ngoại",
                List.of(item), 3, null, 0, hintLevel, 3, List.of("turn-3"), List.of(), null);
    }

    private static LearnerTurnState withError(ObservedError error) {
        return new LearnerTurnState("conv-1", 5L, "turn-3", 3L, null, TutorAction.EXPLAIN, "Khóa ngoại",
                List.of(), 0, error, 3, 0, 3, List.of("turn-3"), List.of("attempt-1"), null);
    }

    private static ObservedError wrongAnswer() {
        return new ObservedError("attempt-1", "msg-1", 1, "A", "B", "Khóa chính của bảng cha",
                "Khóa chính của bảng được tham chiếu", "Khóa ngoại tham chiếu gì?");
    }

    private static TurnPlannerInput.TurnPlannerInputBuilder turn(String question) {
        return TurnPlannerInput.builder()
                .turnId("turn-4")
                .question(question)
                .teachingMode("EXPLAIN_CONCEPT")
                .persistTurn(true)
                .supportLevel("STANDARD")
                .strategyCode("STEP_BY_STEP")
                .strategyInstruction(STRATEGY_BLOCK)
                .learnerState(LearnerTurnState.initial("conv-1"));
    }

    @Test
    void aConceptQuestionIsExplainedWithOneProbeAndNoQuiz() {
        TurnPlan plan = planner.plan(turn("Khóa ngoại là gì?").build());

        assertThat(plan.action()).isEqualTo(TutorAction.EXPLAIN);
        assertThat(plan.turnId()).isEqualTo("turn-4");
        assertThat(plan.probeAllowed()).isTrue();
        assertThat(plan.longQuizRequested()).isFalse();
        assertThat(plan.deepStudyRequested()).isFalse();
        assertThat(plan.awaitStudent()).isEqualTo(TurnPlan.AwaitStudent.ANSWER_PROBE);
        assertThat(plan.strategyCode()).isEqualTo("STEP_BY_STEP");
        assertThat(plan.strategyInstruction()).isEqualTo(STRATEGY_BLOCK);
        assertThat(plan.supportLevel()).isEqualTo("MEDIUM");
        assertThat(plan.targetConcept()).isEqualTo("Khóa ngoại là gì?");
        assertThat(plan.baseStateVersion()).isZero();
        assertThat(plan.plannedBy()).isEqualTo(TurnPlanner.PLANNED_BY_RULES);
        assertThat(plan.reasons()).contains("default-explain");
    }

    @Test
    void reLearningAfterAWrongAnswerReteachesThatError() {
        TurnPlan plan = planner.plan(turn("Ôn lại sau câu 1: Khóa ngoại tham chiếu gì?")
                .understandingRemediation(true)
                .remediationError(wrongAnswer())
                .build());

        assertThat(plan.action()).isEqualTo(TutorAction.RETEACH);
        assertThat(plan.observedError()).isEqualTo(wrongAnswer());
        assertThat(plan.targetConcept()).isEqualTo("Khóa ngoại tham chiếu gì?");
        assertThat(plan.goal()).contains("Khóa chính của bảng cha").contains("Khóa chính của bảng được tham chiếu");
        assertThat(plan.probeAllowed()).isTrue();
        assertThat(plan.strategyCode()).isEqualTo("STEP_BY_STEP");
        assertThat(plan.shareable()).isFalse();
    }

    @Test
    void aReteachWithoutTheResolvedErrorUsesTheStoredOne() {
        TurnPlan plan = planner.plan(turn("Ôn lại sau câu 1")
                .understandingRemediation(true)
                .learnerState(withError(wrongAnswer()))
                .build());

        assertThat(plan.observedError()).isEqualTo(wrongAnswer());
        assertThat(plan.reasons()).contains("error-from-state");
    }

    @Test
    void aHintIsPlannedOnlyWhileAQuestionIsOpen() {
        PendingItem open = probe("msg-1");
        TurnPlan hint = planner.plan(turn("Cho em gợi ý với").learnerState(withPending(open, 0)).build());

        assertThat(hint.action()).isEqualTo(TutorAction.HINT);
        assertThat(hint.respondsTo()).isEqualTo(open);
        assertThat(hint.goal()).contains("hint 1").contains("without revealing");
        assertThat(hint.longQuizRequested()).isFalse();
        assertThat(hint.probeAllowed()).isFalse();
        assertThat(hint.awaitStudent()).isEqualTo(TurnPlan.AwaitStudent.ANSWER_PROBE);
        // A strategy shapes explanations: a hint is not credited to it.
        assertThat(hint.strategyCode()).isNull();
        assertThat(hint.strategyInstruction()).isNull();
        assertThat(hint.reasons()).contains("hint-request", "strategy-not-for-hint");

        TurnPlan nothingOpen = planner.plan(turn("Cho em gợi ý với").build());
        assertThat(nothingOpen.action()).isEqualTo(TutorAction.EXPLAIN);
        assertThat(nothingOpen.respondsTo()).isNull();
        assertThat(nothingOpen.reasons()).contains("hint-without-pending");
    }

    @Test
    void eachFurtherHintGoesOneLevelUp() {
        TurnPlan plan = planner.plan(turn("goi y tiep di").learnerState(withPending(probe("msg-1"), 1)).build());

        assertThat(plan.action()).isEqualTo(TutorAction.HINT);
        assertThat(plan.goal()).contains("hint 2");
    }

    @Test
    void confusionWhileAQuestionIsOpenGetsAHint() {
        TurnPlan plan = planner.plan(turn("em không hiểu").learnerState(withPending(probe("msg-1"), 0)).build());

        assertThat(plan.action()).isEqualTo(TutorAction.HINT);
        assertThat(plan.reasons()).contains("confused-on-pending");
    }

    @Test
    void anAnswerToTheOpenQuestionIsChecked() {
        PendingItem open = probe("msg-1");
        for (String attempt : List.of("Đáp án là B", "em chọn C nhé", "b", "dap an la b", "theo em thì là khóa chính")) {
            TurnPlan plan = planner.plan(turn(attempt).learnerState(withPending(open, 0)).build());

            assertThat(plan.action()).as(attempt).isEqualTo(TutorAction.CHECK_ATTEMPT);
            assertThat(plan.respondsTo()).as(attempt).isEqualTo(open);
            assertThat(plan.strategyCode()).as(attempt).isNull();
            assertThat(plan.probeAllowed()).as(attempt).isFalse();
        }
        TurnPlan nothingOpen = planner.plan(turn("em chọn C nhé").build());
        assertThat(nothingOpen.action()).isEqualTo(TutorAction.EXPLAIN);
    }

    @Test
    void aSubmittedGuidedExerciseIsCheckedNotQuizzedAgain() {
        String review = """
                Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy chấm từng phần.
                Concept học sinh đã hỏi: Khóa ngoại
                Bài làm: ...""";
        TurnPlan plan = planner.plan(turn(review).finishedWorkReview(true).build());

        assertThat(plan.action()).isEqualTo(TutorAction.CHECK_ATTEMPT);
        assertThat(plan.longQuizRequested()).isFalse();
        assertThat(plan.targetConcept()).isEqualTo("Khóa ngoại");
        assertThat(plan.reasons()).contains("finished-work-review");
    }

    @Test
    void theMultipleChoiceCheckTurnIsACheck() {
        TurnPlan plan = planner.plan(turn("Em chọn B cho câu hỏi này").persistTurn(false).build());

        assertThat(plan.action()).isEqualTo(TutorAction.CHECK_ATTEMPT);
        assertThat(plan.respondsTo()).isNull();
    }

    @Test
    void vagueConfusionWithNothingOpenAsksWhatIsUnclear() {
        TurnPlan plan = planner.plan(turn("em không hiểu gì cả").build());

        assertThat(plan.action()).isEqualTo(TutorAction.ASK_DIAGNOSIS);
        assertThat(plan.awaitStudent()).isEqualTo(TurnPlan.AwaitStudent.CLARIFY);
        assertThat(plan.probeAllowed()).isFalse();
        assertThat(plan.strategyCode()).isNull();

        TurnPlan named = planner.plan(turn("em không hiểu khóa ngoại").build());
        assertThat(named.action()).isEqualTo(TutorAction.EXPLAIN);
        assertThat(named.reasons()).contains("confusion-names-concept");
    }

    @Test
    void aSummaryRequestIsARecap() {
        TurnPlan plan = planner.plan(turn("Tóm tắt giúp em những gì đã học").build());

        assertThat(plan.action()).isEqualTo(TutorAction.RECAP);
        assertThat(plan.probeAllowed()).isFalse();
        assertThat(plan.strategyCode()).isNull();
    }

    @Test
    void lessonsAndStudyStartsAreTaughtAsLessons() {
        TurnPlan guided = planner.plan(turn("Khóa chính").guidedLesson(true).build());
        assertThat(guided.action()).isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(guided.probeAllowed()).isTrue();

        TurnPlan started = planner.plan(turn("Bắt đầu bài 2: Khóa chính và khóa ngoại").build());
        assertThat(started.action()).isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(started.targetConcept()).isEqualTo("Khóa chính và khóa ngoại");

        assertThat(planner.plan(turn("Khóa chính").teachingMode("LESSON_TEACH").build()).action())
                .isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(planner.plan(turn("hoc chuong 3 di").build()).action()).isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(planner.plan(turn("Tôi muốn học").topiclessStudyStart(true).build()).action())
                .isEqualTo(TutorAction.TEACH_LESSON);
    }

    @Test
    void theLongQuizRunsOnlyWhenAskedFor() {
        assertThat(planner.plan(turn("Giải thích khóa ngoại").build()).longQuizRequested()).isFalse();
        assertThat(planner.plan(turn("Tôi muốn tìm hiểu về khóa ngoại").build()).longQuizRequested()).isFalse();

        TurnPlan exercises = planner.plan(turn("Cho em bài tập về khóa ngoại").build());
        assertThat(exercises.longQuizRequested()).isTrue();
        assertThat(exercises.probeAllowed()).isFalse();
        assertThat(exercises.awaitStudent()).isEqualTo(TurnPlan.AwaitStudent.TRY_EXERCISE);

        TurnPlan quiz = planner.plan(turn("Kiểm tra kiến thức của tôi về khóa ngoại").build());
        assertThat(quiz.longQuizRequested()).isTrue();
        assertThat(quiz.awaitStudent()).isEqualTo(TurnPlan.AwaitStudent.ANSWER_PROBE);

        assertThat(planner.plan(turn("quiz me on foreign keys").build()).longQuizRequested()).isTrue();
        assertThat(planner.plan(turn("Khóa ngoại").teachingMode("EXAM_PRACTICE").build()).longQuizRequested())
                .isTrue();
        assertThat(planner.plan(turn("Khóa ngoại").sessionPhase("PRACTICE").build()).longQuizRequested()).isTrue();
    }

    @Test
    void deepStudyTopicsOnlyWhenAskedFor() {
        assertThat(planner.plan(turn("Giải thích index").build()).deepStudyRequested()).isFalse();

        TurnPlan deepPath = planner.plan(turn("Gợi ý học chuyên sâu bài 2").build());
        assertThat(deepPath.action()).isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(deepPath.deepStudyRequested()).isTrue();
        assertThat(deepPath.probeAllowed()).isFalse();

        TurnPlan deepTeach = planner.plan(turn("Đào sâu bài 2: Index phân cụm").build());
        assertThat(deepTeach.action()).isEqualTo(TutorAction.TEACH_LESSON);
        assertThat(deepTeach.deepStudyRequested()).isTrue();
        assertThat(deepTeach.probeAllowed()).isTrue();

        assertThat(planner.plan(turn("Em muốn tìm hiểu thêm về index").build()).deepStudyRequested()).isTrue();
    }

    @Test
    void aSharedAnswerNeedsNothingOpenAndNoPersonalContext() {
        assertThat(planner.plan(turn("Khóa ngoại là gì?").standaloneShareable(true).build()).shareable()).isTrue();
        assertThat(planner.plan(turn("Khóa ngoại là gì?").build()).shareable()).isFalse();

        TurnPlan withOpenQuestion = planner.plan(turn("Khóa ngoại là gì?").standaloneShareable(true)
                .learnerState(withPending(probe("msg-1"), 0)).build());
        assertThat(withOpenQuestion.action()).isEqualTo(TutorAction.EXPLAIN);
        assertThat(withOpenQuestion.shareable()).isFalse();
        assertThat(withOpenQuestion.reasons()).contains("not-shared:learner-state");

        assertThat(planner.plan(turn("Khóa ngoại là gì?").standaloneShareable(true)
                .learnerState(withError(wrongAnswer())).build()).shareable()).isFalse();

        StudentLearningContext misconception = new StudentLearningContext("s1", "DBI202", null, "Khóa ngoại",
                List.of(), List.of("Nhầm khóa ngoại với khóa chính"), List.of(), List.of(), List.of(), "NEUTRAL",
                "- Misconception: ...");
        assertThat(planner.plan(turn("Khóa ngoại là gì?").standaloneShareable(true)
                .learningContext(misconception).build()).shareable()).isFalse();
        assertThat(planner.plan(turn("Khóa ngoại là gì?").standaloneShareable(true)
                .learningContext(StudentLearningContext.EMPTY).build()).shareable()).isTrue();

        assertThat(planner.plan(turn("Cho em gợi ý").standaloneShareable(true)
                .learnerState(withPending(probe("msg-1"), 0)).build()).shareable()).isFalse();
    }

    @Test
    void supportLevelsMapToTheThreePlanLevels() {
        assertThat(TurnPlanner.supportLevel("HIGH_SUPPORT")).isEqualTo("HIGH");
        assertThat(TurnPlanner.supportLevel("STANDARD")).isEqualTo("MEDIUM");
        assertThat(TurnPlanner.supportLevel("CHALLENGE")).isEqualTo("LOW");
        assertThat(TurnPlanner.supportLevel(null)).isEqualTo("MEDIUM");
    }

    @Test
    void theRefinerIsConsultedOnlyWhenSwitchedOnAndTheRulesAreUnsure() {
        AtomicInteger calls = new AtomicInteger();
        TurnPlanRefiner refiner = (input, rulePlan) -> {
            calls.incrementAndGet();
            return Optional.empty();
        };
        TurnPlanner off = new TurnPlanner(TutorTurnPipelineSettings.enabledForTest(), refiner);
        off.plan(turn("Cho em gợi ý").build());
        assertThat(calls).hasValue(0);

        TurnPlanner on = new TurnPlanner(new TutorTurnPipelineSettings(true, 170, 1, true), refiner);
        on.plan(turn("Khóa ngoại là gì?").build());
        assertThat(calls).as("a clear rule needs no second opinion").hasValue(0);
        TurnPlan unsure = on.plan(turn("Cho em gợi ý").build());
        assertThat(calls).hasValue(1);
        assertThat(unsure.action()).isEqualTo(TutorAction.EXPLAIN);
    }
}
