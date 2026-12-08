package com.ragapi.harness.util;

import com.ragapi.dto.UnderstandingCheckPayload;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class UnderstandingCheckExtractorTest {

    @Test
    void extractsTypedQuizAndKeepsAnswerMetadataOutOfOptions() {
        String answer = """
                ## Kiểm tra hiểu
                Câu hỏi: Phương thức nào chạy đầu tiên?
                A. service() xử lý request
                B. init() khởi tạo tài nguyên
                C. destroy() Đáp án: B Giải thích: init() chạy trước service().

                ## Lưu ý để học tốt hơn
                - Ôn vòng đời Servlet
                """;

        UnderstandingCheckPayload quiz = UnderstandingCheckExtractor.extract(answer);

        assertThat(quiz).isNotNull();
        assertThat(quiz.getQuestion()).isEqualTo("Phương thức nào chạy đầu tiên?");
        assertThat(quiz.getOptions()).extracting(UnderstandingCheckPayload.Option::getText)
                .containsExactly("service() xử lý request", "init() khởi tạo tài nguyên", "destroy()");
        assertThat(quiz.getCorrectKey()).isEqualTo("B");
        assertThat(quiz.getExplanation()).isEqualTo("init() chạy trước service().");
    }

    @Test
    void extractAllReturnsEveryQuizItemInOrder() {
        String answer = """
                ## Giải thích
                Nội dung bài học.

                ## Kiểm tra hiểu

                Q1.
                Câu một là gì?
                A. Một
                B. Hai
                Đáp án đúng: B
                Giải thích: Vì hai.

                Q2.
                Câu hai là gì?
                A. Một
                B. Hai
                Đáp án đúng: A
                Giải thích: Vì một.

                Q3.
                Câu ba là gì?
                A. Một
                B. Hai
                Đáp án đúng: B
                Giải thích: Vì hai.
                """;

        var checks = UnderstandingCheckExtractor.extractAll(answer);

        assertThat(checks).hasSize(3);
        assertThat(checks.get(0).getQuestion()).isEqualTo("Câu một là gì?");
        assertThat(checks.get(1).getQuestion()).isEqualTo("Câu hai là gì?");
        assertThat(checks.get(2).getQuestion()).isEqualTo("Câu ba là gì?");
        // The singular extractor still returns only the first item.
        assertThat(UnderstandingCheckExtractor.extract(answer).getQuestion()).isEqualTo("Câu một là gì?");
    }

    @Test
    void returnsNullForOrdinaryAnswer() {
        assertThat(UnderstandingCheckExtractor.extract("Giải thích vòng đời Servlet.")).isNull();
    }

    @Test
    void hidesAnswerMetadataUntilTheStudentSubmits() {
        String answer = """
                ## Kiểm tra hiểu
                Câu hỏi: Spring dùng thành phần nào?
                A. Filter
                B. ViewResolver
                C. Listener
                Đáp án: B
                Giải thích: ViewResolver phân giải tên view.

                ## Học chuyên sâu
                - MVC
                """;

        UnderstandingCheckPayload stored = UnderstandingCheckExtractor.extract(answer);
        UnderstandingCheckPayload student = UnderstandingCheckExtractor.studentView(stored, false);
        String visible = UnderstandingCheckExtractor.stripHiddenAnswerMetadata(answer);

        assertThat(student.getCorrectKey()).isEmpty();
        assertThat(student.getExplanation()).isEmpty();
        assertThat(visible).doesNotContain("Đáp án:", "Giải thích:");
        assertThat(visible).contains("## Học chuyên sâu");
    }

    /** Q3 of the 2026-12-08 deadlock lesson: the model wrote the right answer as B. */
    private static final String DEADLOCK_QUIZ = """
            ## Kiểm tra hiểu

            Q1.
            <question>
            Trong bối cảnh của hệ điều hành, tại sao việc tránh deadlock (trạng thái deadlock) lại quan trọng?
            A. Để tăng số lượng tiến trình có thể chạy đồng thời.
            B. Để đảm bảo hệ thống hoạt động ổn định và tránh tình trạng bị treo hoặc ngừng hoạt động.
            C. Để giảm thiểu lượng bộ nhớ cần thiết cho hệ thống.
            D. Để cải thiện hiệu suất của các thiết bị ngoại vi.
            Đáp án đúng: B
            Giải thích: Deadlock có thể dẫn đến hệ thống bị treo.

            ## Học chuyên sâu
            - Thuật toán Banker
            """;

    @Test
    void hiddenQuizIsShownInTheGradedOrderWithoutKeys() {
        List<UnderstandingCheckPayload> graded = UnderstandingCheckExtractor.extractAll(DEADLOCK_QUIZ);
        String visible = UnderstandingCheckExtractor.stripHiddenAnswerMetadata(DEADLOCK_QUIZ);
        List<UnderstandingCheckPayload> shown = UnderstandingCheckExtractor.extractAll(visible);

        assertThat(visible).doesNotContain("Đáp án", "Giải thích", "<question>");
        assertThat(visible).contains("## Học chuyên sâu");
        assertThat(shown).hasSize(1);
        // Same question, same keys, same texts, same order as the copy the server grades.
        assertThat(shown.get(0).getQuestion()).isEqualTo(graded.get(0).getQuestion());
        assertThat(shown.get(0).getOptions()).containsExactlyElementsOf(graded.get(0).getOptions());
        assertThat(shown.get(0).getCorrectKey()).isEmpty();
        String correctText = graded.get(0).getOptions().stream()
                .filter(option -> option.getKey().equals(graded.get(0).getCorrectKey()))
                .findFirst().orElseThrow().getText();
        assertThat(correctText).startsWith("Để đảm bảo hệ thống hoạt động ổn định");
        // Rendering twice changes nothing.
        assertThat(UnderstandingCheckExtractor.stripHiddenAnswerMetadata(visible)).isEqualTo(visible);
    }

    @Test
    void dropsPromptPlaceholderTagsFromTheQuestion() {
        UnderstandingCheckPayload quiz = UnderstandingCheckExtractor.extract(DEADLOCK_QUIZ);

        assertThat(quiz.getQuestion())
                .isEqualTo("Trong bối cảnh của hệ điều hành, tại sao việc tránh deadlock (trạng thái deadlock) lại quan trọng?");
    }

    @Test
    void keepsAnInlineLetterInsideTheQuestionText() {
        // Stored 2026-12-08: the old normalizer broke "tài nguyên B. P2" onto its own line.
        String answer = """
                ## Kiểm tra hiểu

                Q1.
                Giả sử một hệ thống có hai tiến trình, P1 và P2. P1 yêu cầu tài nguyên A, sau đó yêu cầu tài nguyên
                B. P2 yêu cầu tài nguyên B, sau đó yêu cầu tài nguyên
                A. Điều này mô tả một tình huống nào?
                A. Một ví dụ về hệ thống hoạt động hiệu quả, nơi các tài nguyên được sử dụng tối đa.
                B. Một ví dụ về deadlock, nơi hai tiến trình chờ đợi lẫn nhau để giải phóng tài nguyên.
                C. Một ví dụ về hệ thống có độ tin cậy cao, nơi các tiến trình có thể tự phục hồi sau lỗi.
                D. Một ví dụ về hệ thống có tính mở rộng cao, nơi có thể dễ dàng thêm các tiến trình mới.
                Đáp án đúng: B
                Giải thích: Hai tiến trình chờ nhau tạo thành vòng chờ.
                """;

        UnderstandingCheckPayload quiz = UnderstandingCheckExtractor.extract(answer);

        assertThat(quiz.getQuestion()).isEqualTo(
                "Giả sử một hệ thống có hai tiến trình, P1 và P2. P1 yêu cầu tài nguyên A, sau đó yêu cầu "
                        + "tài nguyên B. P2 yêu cầu tài nguyên B, sau đó yêu cầu tài nguyên A. "
                        + "Điều này mô tả một tình huống nào?");
        assertThat(quiz.getOptions()).hasSize(4);
        assertThat(quiz.getOptions()).extracting(UnderstandingCheckPayload.Option::getKey)
                .containsExactly("A", "B", "C", "D");
    }

    @Test
    void rejectsAnItemWhoseLabelsNeverReadABCD() {
        String answer = """
                ## Kiểm tra hiểu
                Câu hỏi: Câu này hỏi gì?
                B. Một
                B. Hai
                D. Ba
                Đáp án: B
                """;

        assertThat(UnderstandingCheckExtractor.extract(answer)).isNull();
    }
}
