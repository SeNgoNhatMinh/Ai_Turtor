package com.ragapi.harness.answer.orchestration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CourseAnswerWorkerPipelineReviewTest {

    private static final String QUESTION = """
            Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.
            Concept học sinh đã hỏi: Hàm input nhận dữ liệu thế nào?
            Các câu trắc nghiệm đều đúng.
            """;

    @Test
    void correctFinishedWorkDoesNotLaunchAnotherQuizOrExercise() {
        String graded = """
                ## 1. Chỗ điền
                - Chỗ 1: Đúng. Em dùng input đúng theo bài.
                ## 3. Giảng lại theo concept đã hỏi
                Đoạn giảng lại không cần thiết.
                ## Bài tập có hướng dẫn
                Điền ____.
                """;

        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(QUESTION, graded)).isFalse();
        assertThat(CourseAnswerWorkerPipeline.stripCompletedReviewExtras(graded))
                .contains("Chỗ 1: Đúng")
                .doesNotContain("Đoạn giảng lại", "Điền ____");
    }

    @Test
    void wrongBlankStillNeedsFollowUp() {
        String graded = """
                ## 1. Chỗ điền
                - Chỗ 1: Chưa đúng. input luôn trả về chuỗi.
                """;

        assertThat(CourseAnswerWorkerPipeline.reviewNeedsFollowUp(QUESTION, graded)).isTrue();
    }
}
