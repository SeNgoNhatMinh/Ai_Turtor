package com.ragapi.harness.answer.policy;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewQuizMistakesTest {

    /** The hidden review turn as the student app builds it (understandingCheck.js). */
    private static final String REVIEW_WITH_INDENT = """
            Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.

            Concept học sinh đã hỏi: Vòng đời Servlet

            Bài tập có hướng dẫn đã điền:
            public void ____() { }

            Câu trắc nghiệm chưa đúng:
            - Câu 1: Phương thức nào được gọi một lần khi Servlet khởi tạo?
              Đã chọn: B. service()
              Đáp án đúng: A. init()
            - Câu 2: doPost() xử lý loại request nào?
              Đã chọn: A. GET
              Đáp án đúng: B. POST
            - Câu 3: Khi nào destroy() chạy?
              Đã chọn: C. Mỗi request
              Đáp án đúng: A. Khi container gỡ Servlet

            Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng. Chỗ sai thì viết lại đúng đoạn đó.

            Với mỗi chỗ sai (bài tập và quiz), chỉ rõ sai ở đâu.
            """;

    @Test
    void keepsEveryWrongItemWhenDetailLinesAreIndented() {
        String block = CourseAnswerRequestPolicyService.reviewQuizMistakes(REVIEW_WITH_INDENT);

        assertThat(block).contains("- Câu 1:", "- Câu 2:", "- Câu 3:", "Đáp án đúng: A. Khi container gỡ Servlet");
        assertThat(block).doesNotContain("Chấm từng chỗ", "Với mỗi chỗ sai");
        assertThat(CourseAnswerRequestPolicyService.reviewQuizMistakeCount(REVIEW_WITH_INDENT)).isEqualTo(3);
    }

    @Test
    void keepsEveryWrongItemWhenTheIndentWasStripped() {
        // Seen in production logs: the detail lines arrive without their indent.
        String flattened = REVIEW_WITH_INDENT.replaceAll("(?m)^\\s+(Đã chọn|Đáp án đúng)", "$1");

        String block = CourseAnswerRequestPolicyService.reviewQuizMistakes(flattened);

        assertThat(block).contains("- Câu 1:", "- Câu 2:", "- Câu 3:", "Đã chọn: C. Mỗi request");
        assertThat(block).doesNotContain("Chấm từng chỗ");
        assertThat(CourseAnswerRequestPolicyService.reviewQuizMistakeCount(flattened)).isEqualTo(3);
    }

    @Test
    void keepsAMultiLineQuestionTogetherAndStopsAtTheNextInstruction() {
        String review = """
                Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.
                Câu trắc nghiệm chưa đúng:
                - Câu 2: Đoạn code sau in ra gì?
                for i in range(2):
                print(i)
                Đã chọn: A. 1 2
                Đáp án đúng: B. 0 1
                Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng.
                """;

        String block = CourseAnswerRequestPolicyService.reviewQuizMistakes(review);

        assertThat(block).contains("for i in range(2):", "print(i)", "Đáp án đúng: B. 0 1");
        assertThat(block).doesNotContain("Chấm từng chỗ");
        assertThat(CourseAnswerRequestPolicyService.reviewQuizMistakeCount(review)).isEqualTo(1);
    }

    @Test
    void allRightReviewAndOrdinaryQuestionHaveNoMistakes() {
        String allRight = """
                Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.

                Các câu trắc nghiệm đều đúng.

                Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng.
                """;

        assertThat(CourseAnswerRequestPolicyService.reviewQuizMistakes(allRight)).isEmpty();
        assertThat(CourseAnswerRequestPolicyService.reviewQuizMistakeCount(allRight)).isZero();
        assertThat(CourseAnswerRequestPolicyService.reviewQuizMistakes(
                "Câu trắc nghiệm chưa đúng:\n- Câu 1: x")).isEmpty();
    }
}
