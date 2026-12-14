package com.ragapi.harness.turn;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TurnOutcomeTest {

    private static TurnPlan exercisePlan() {
        return new TurnPlan("turn-1", TutorAction.TEACH_LESSON, "selected concept", "teach",
                null, null, "STANDARD", null, null, null,
                TurnPlan.AwaitStudent.TRY_EXERCISE, false, false, false,
                false, 0, "rules", List.of());
    }

    @Test
    void omittedOrRejectedExerciseDoesNotCreateAPendingStudentTask() {
        assertThat(TurnOutcome.askedItemsOf("## Giải thích\nKhái niệm được giải thích.", exercisePlan()))
                .isEmpty();
        assertThat(TurnOutcome.askedItemsOf(
                "## Bài tập có hướng dẫn\nHãy suy nghĩ về khái niệm này.", exercisePlan()))
                .isEmpty();
    }

    @Test
    void deliveredGuidedExerciseCreatesOnePendingStudentTask() {
        String answer = "## Giải thích\nKhái niệm được giải thích.\n\n"
                + "## Bài tập có hướng dẫn\n\nĐiền phần còn thiếu: ____";

        assertThat(TurnOutcome.askedItemsOf(answer, exercisePlan()))
                .hasSize(1)
                .first()
                .extracting(TurnOutcome.AskedItem::kind)
                .isEqualTo(PendingItem.Kind.EXERCISE);
    }
}
