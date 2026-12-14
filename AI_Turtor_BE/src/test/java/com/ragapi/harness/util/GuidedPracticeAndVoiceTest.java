package com.ragapi.harness.util;

import com.ragapi.harness.answer.generation.SupportLevelPrompt;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuidedPracticeAndVoiceTest {

    private static final String LESSON = """
            ## 1. Giải thích
            Servlet nhận request GET qua doGet.

            ## Nguồn tài liệu đã dùng
            - mat-1
            """;

    @Test
    void noSupportLevelInventsAnExerciseWhenNoCheckedExerciseExists() {
        for (SupportLevelPrompt level : SupportLevelPrompt.values()) {
            String out = GuidedPracticeGuard.ensure(LESSON, "Bắt đầu bài 2: Servlet", level);
            assertThat(GuidedPracticeGuard.hasUsablePractice(out)).as(level.name()).isFalse();
            assertThat(out).contains("Servlet nhận request GET qua doGet.");
        }
    }

    @Test
    void topicExtractionDoesNotCreateAnUnverifiedExercise() {
        assertThat(GuidedPracticeGuard.topicOf("Tôi muốn tìm hiểu về Bài 1: Giới thiệu nền tảng Java EE."))
                .isEqualTo("\"Giới thiệu nền tảng Java EE\"");
        assertThat(GuidedPracticeGuard.topicOf("Giải thích Cấu trúc rẽ nhánh & Vòng lặp bằng ví dụ đơn giản."))
                .isEqualTo("\"Cấu trúc rẽ nhánh & Vòng lặp\"");
        assertThat(GuidedPracticeGuard.topicOf("Bắt đầu bài 2: Servlet")).isEqualTo("\"Servlet\"");
        String out = GuidedPracticeGuard.ensure(LESSON,
                "Tôi muốn tìm hiểu về Bài 1: Giới thiệu nền tảng Java EE", SupportLevelPrompt.HIGH_SUPPORT);
        assertThat(out).doesNotContain("Tôi muốn tìm hiểu", "Bài tập có hướng dẫn")
                .contains("Servlet nhận request GET qua doGet.");
    }

    @Test
    void dropsHintsThatHandOverTheAnswer() {
        // Review-turn exercise from 2026-12-08: the examples and the hint were the answers.
        String answer = """
                ## 3. Giải thích
                Nội dung.

                ## 4. Bài tập có hướng dẫn

                Công việc: luyện tập các điều kiện và biện pháp liên quan tới deadlock.

                ```markdown
                Deadlock xảy ra khi một nhóm tiến trình cùng lúc thực hiện những điều kiện sau:
                1. ________ (định nghĩa điều kiện cần thiết cho deadlock)
                2. ________ (định nghĩa điều kiện cần thiết khác)

                Để tránh deadlock, hệ thống có thể áp dụng một trong các phương pháp sau:
                - Phương pháp ________ (đưa ra một phương pháp cụ thể, ví dụ: “prevention”)
                - Phương pháp ________ (đưa ra một phương pháp khác, ví dụ: “avoidance”)
                ```

                *(Gợi ý cho ô trống khó nhất: “circular wait” – đây là điều kiện cuối cùng trong chuỗi 4 điều kiện deadlock.)*
                """;

        String out = GuidedPracticeGuard.ensure(answer, "Deadlock", SupportLevelPrompt.STANDARD);

        assertThat(out).doesNotContain("prevention", "avoidance", "circular wait", "Gợi ý cho ô trống");
        assertThat(out).contains("- Phương pháp ________ (đưa ra một phương pháp cụ thể)",
                "1. ________ (định nghĩa điều kiện cần thiết cho deadlock)",
                "Công việc: luyện tập");
        assertThat(count(out, "________")).isEqualTo(4);
    }

    @Test
    void keepsTheBlankWhenOnlyItsHintQuotesTheAnswer() {
        String section = "## Bài tập có hướng dẫn\n```\n1. Điều kiện cuối: ____ — gợi ý: “circular wait”\n```";

        assertThat(GuidedPracticeGuard.withoutAnswerHints(section))
                .contains("1. Điều kiện cuối: ____")
                .doesNotContain("circular wait");
    }

    @Test
    void lessonTermsAloneDoNotAuthorizeAnExercise() {
        // Lesson from 2026-12-08 where Worker 1 wrote no exercise.
        String lesson = """
                ## 3. Điều kiện cần thiết để xảy ra deadlock
                - **Mutual exclusion**: tài nguyên chỉ được một tiến trình duy nhất nắm giữ.
                - **Hold and wait**: tiến trình giữ tài nguyên và đang chờ thêm tài nguyên khác.
                - **No preemption**: tài nguyên không thể lấy lại từ tiến trình mà không đồng ý.
                - **Circular wait**: chuỗi tiến trình chờ lẫn nhau thành vòng tròn.

                ## Nguồn tài liệu đã dùng
                - Chương 6
                """;

        String standard = GuidedPracticeGuard.ensure(lesson,
                "Tôi muốn tìm hiểu về Bài 6: Trạng thái deadlock (Deadlocks).", SupportLevelPrompt.STANDARD);
        String high = GuidedPracticeGuard.ensure(lesson, "Deadlock", SupportLevelPrompt.HIGH_SUPPORT);

        assertThat(standard).contains("Mutual exclusion", "Hold and wait")
                .doesNotContain("Bài tập có hướng dẫn", "____");
        assertThat(high).doesNotContain("Bài tập có hướng dẫn", "____");
    }

    @Test
    void keepsTheModelExerciseOnceAndDropsDuplicates() {
        String answer = """
                ## 1. Giải thích
                Nội dung.

                ## 2. Bài tập có hướng dẫn
                ```
                void ____() {}
                ```

                ## 3. Bài tập có hướng dẫn
                Không có chỗ trống.
                """;
        String out = GuidedPracticeGuard.ensure(answer, "doGet", SupportLevelPrompt.STANDARD);
        assertThat(count(out, "Bài tập có hướng dẫn")).isEqualTo(1);
        assertThat(out).contains("void ____() {}");
    }

    @Test
    void removesVocativesLikeEmOi() {
        String out = StudentVoiceFilter.clean("""
                Em ơi, vòng lặp for lặp qua dãy.
                Chào bạn! Biến là tên gọi.
                Hãy thử lại nhé em.
                Đáp án đúng là B, em ơi.
                Xem lại phần ví dụ, bạn nhé.
                ```
                String em = "em ơi";
                ```
                """);
        assertThat(out).contains("Vòng lặp for lặp qua dãy.");
        assertThat(out).contains("Biến là tên gọi.");
        assertThat(out).contains("Hãy thử lại nhé.");
        assertThat(out).contains("Đáp án đúng là B.");
        assertThat(out).contains("Xem lại phần ví dụ nhé.");
        assertThat(out).contains("String em = \"em ơi\";");
        assertThat(out.replace("String em = \"em ơi\";", "")).doesNotContainIgnoringCase("em ơi")
                .doesNotContainIgnoringCase("chào bạn");
    }

    @Test
    void removesSourceLeadInsAndPronounOpeners() {
        String out = StudentVoiceFilter.clean("""
                Từ trong chương 4, vòng lặp for lặp qua dãy.
                - Theo tài liệu: hàm len trả về độ dài.
                Em cần nhớ điều này. Bạn có thể dùng `em` trong code.
                Chương 3 cho biết: biến là tên gọi.
                ```
                Em cần giữ nguyên trong code
                ```
                """);
        assertThat(out).contains("Vòng lặp for lặp qua dãy.");
        assertThat(out).contains("- Hàm len trả về độ dài.");
        assertThat(out).contains("Cần nhớ điều này. Có thể dùng `em` trong code.");
        assertThat(out).contains("Biến là tên gọi.");
        assertThat(out).contains("Em cần giữ nguyên trong code");
        assertThat(out).doesNotContain("chương 4").doesNotContain("Theo tài liệu");
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + needle.length())) n++;
        return n;
    }
}
