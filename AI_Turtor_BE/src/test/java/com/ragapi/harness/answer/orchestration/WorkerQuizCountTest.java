package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.answer.generation.SupportLevelPrompt;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerQuizCountTest {

    private static String quiz(int items) {
        StringBuilder text = new StringBuilder();
        for (int item = 1; item <= items; item++) {
            text.append("Q").append(item).append(".\n")
                    .append("Câu hỏi số ").append(item).append("?\n")
                    .append("A. một\nB. hai\nC. ba\nD. bốn\n")
                    .append("Đáp án đúng: B\n")
                    .append("Giải thích: vì hai.\n\n");
        }
        return text.toString();
    }

    private static java.util.function.Supplier<String> replies(String... outputs) {
        Deque<String> queue = new ArrayDeque<>(List.of(outputs));
        return () -> queue.isEmpty() ? "" : queue.poll();
    }

    @Test
    void countsQuestionsByAnswerKey() {
        assertThat(CourseAnswerWorkerPipeline.countQuizItems(quiz(1))).isEqualTo(1);
        assertThat(CourseAnswerWorkerPipeline.countQuizItems(quiz(3))).isEqualTo(3);
        assertThat(CourseAnswerWorkerPipeline.countQuizItems("""
                Câu hỏi: Câu dễ hơn?
                A. x
                B. y
                C. z
                Đáp án: C
                Giải thích: vì z.
                """)).isEqualTo(1);
        assertThat(CourseAnswerWorkerPipeline.countQuizItems("")).isZero();
    }

    @Test
    void retriesAShortQuizUntilTheLevelMinimumIsMet() {
        String quiz = CourseAnswerWorkerPipeline.produceQuiz(replies(quiz(1), quiz(3)), 3, 3);

        assertThat(CourseAnswerWorkerPipeline.countQuizItems(quiz)).isEqualTo(3);
    }

    @Test
    void keepsTheLongestShortQuizInsteadOfDroppingIt() {
        AtomicInteger calls = new AtomicInteger();
        String[] outputs = {quiz(1), quiz(2), "không phải quiz"};

        String quiz = CourseAnswerWorkerPipeline.produceQuiz(
                () -> outputs[calls.getAndIncrement()], 3, 3);

        assertThat(calls.get()).isEqualTo(3);
        assertThat(CourseAnswerWorkerPipeline.countQuizItems(quiz)).isEqualTo(2);
    }

    @Test
    void cutsQuestionsPastTheLevelMaximum() {
        String quiz = CourseAnswerWorkerPipeline.produceQuiz(replies(quiz(5)), 3, 3);

        assertThat(CourseAnswerWorkerPipeline.countQuizItems(quiz)).isEqualTo(3);
        assertThat(quiz).contains("Q3.").doesNotContain("Q4.", "Câu hỏi số 4");
    }

    @Test
    void returnsNothingWhenNoAttemptIsAQuiz() {
        assertThat(CourseAnswerWorkerPipeline.produceQuiz(replies("", "xin chào", "Q1. thiếu đáp án"), 1, 1))
                .isEmpty();
    }

    @Test
    void reviewWithMoreWrongItemsThanTheLevelAsksForEveryOne() {
        assertThat(CourseAnswerWorkerPipeline.reviewQuizCountInstruction(4, 4))
                .contains("exactly 4", "one for each wrong quiz item");
        assertThat(CourseAnswerWorkerPipeline.reviewQuizCountInstruction(4, 5))
                .contains("4 to 5", "no fewer than 4");
    }

    @Test
    void levelBoundsMatchTheirPromptInstruction() {
        assertThat(SupportLevelPrompt.HIGH_SUPPORT.minQuizItems()).isEqualTo(2);
        assertThat(SupportLevelPrompt.HIGH_SUPPORT.maxQuizItems()).isEqualTo(3);
        assertThat(SupportLevelPrompt.STANDARD.minQuizItems()).isEqualTo(3);
        assertThat(SupportLevelPrompt.STANDARD.maxQuizItems()).isEqualTo(3);
        assertThat(SupportLevelPrompt.CHALLENGE.minQuizItems()).isEqualTo(3);
        assertThat(SupportLevelPrompt.CHALLENGE.maxQuizItems()).isEqualTo(5);
        for (SupportLevelPrompt level : SupportLevelPrompt.values()) {
            String instruction = level.quizCountInstruction();
            assertThat(instruction).contains(String.valueOf(level.maxQuizItems()));
        }
    }
}
