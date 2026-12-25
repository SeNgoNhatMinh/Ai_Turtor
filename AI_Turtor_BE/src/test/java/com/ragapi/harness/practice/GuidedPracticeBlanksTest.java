package com.ragapi.harness.practice;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuidedPracticeBlanksTest {

    private static final String LESSON = """
            ## 1. Giải thích khái niệm
            jspInit() chạy một lần khi trang JSP được khởi tạo; jspDestroy() chạy khi trang bị gỡ.

            ## 2. Bài tập có hướng dẫn
            Điền vào chỗ trống:
            ```java
            public void jspInit() {
                // Phương thức này chạy ____ lần (gợi ý: đếm số lần khởi tạo)
            }
            public void ____() { // dọn tài nguyên
            }
            ```

            ## Kiểm tra hiểu
            Q1. Câu hỏi ____ không thuộc bài tập.
            """;

    @Test
    void numbersTheBlanksOfTheFencedExerciseLikeTheStudentScreen() {
        GuidedPracticeBlanks.Practice practice = GuidedPracticeBlanks.extract(LESSON).orElseThrow();

        assertThat(practice.blankCount()).isEqualTo(2);
        assertThat(practice.answerCount()).isEqualTo(2);
        assertThat(practice.section()).startsWith("## 2. Bài tập có hướng dẫn")
                .doesNotContain("Kiểm tra hiểu");
        assertThat(practice.blanks().get(0).index()).isEqualTo(1);
        assertThat(practice.blanks().get(0).line())
                .isEqualTo("// Phương thức này chạy [[1]] lần (gợi ý: đếm số lần khởi tạo)");
        assertThat(practice.blanks().get(0).hint()).isEqualTo("đếm số lần khởi tạo");
        assertThat(practice.blanks().get(1).line()).isEqualTo("public void [[2]]() { // dọn tài nguyên");
        assertThat(practice.blanks().get(1).hint()).isEmpty();
        assertThat(practice.numberedExercise())
                .contains("chạy [[1]] lần", "public void [[2]]()")
                .doesNotContain("____", "```");
    }

    @Test
    void readsTemplateBlanksWithoutAFence() {
        String lesson = """
                ## Bài tập có hướng dẫn
                - Ý chính của jspInit(): ____ (gợi ý: chạy khi nào)
                - Ý chính của jspDestroy(): 【 】
                - Ví dụ dùng: [...]
                """;

        GuidedPracticeBlanks.Practice practice = GuidedPracticeBlanks.extract(lesson).orElseThrow();

        assertThat(practice.blankCount()).isEqualTo(3);
        assertThat(practice.blanks().get(0).hint()).isEqualTo("chạy khi nào");
        assertThat(practice.blanks().get(2).line()).isEqualTo("- Ví dụ dùng: [[3]]");
    }

    @Test
    void countsTodoAsABlankAndKeepsOtherLinesOfTheCode() {
        String lesson = """
                ## 3. Bài tập có hướng dẫn
                ```python
                total = 0
                # TODO: cộng từng số vào total
                print(total)
                ```
                """;

        GuidedPracticeBlanks.Practice practice = GuidedPracticeBlanks.extract(lesson).orElseThrow();

        assertThat(practice.blankCount()).isEqualTo(1);
        assertThat(practice.blankSource()).startsWith("total = 0").endsWith("print(total)");
        assertThat(practice.blanks().get(0).line()).isEqualTo("# [[1]]: cộng từng số vào total");
    }

    @Test
    void freeAnswerExerciseStillHasOneAnswer() {
        String lesson = """
                ## Bài tập có hướng dẫn
                Viết một câu giải thích khi nào jspDestroy() được gọi.
                ## Quiz tự luyện
                Q1. ...
                """;

        GuidedPracticeBlanks.Practice practice = GuidedPracticeBlanks.extract(lesson).orElseThrow();

        assertThat(practice.blankCount()).isZero();
        assertThat(practice.answerCount()).isEqualTo(1);
        assertThat(practice.numberedExercise()).isEqualTo("Viết một câu giải thích khi nào jspDestroy() được gọi.");
    }

    @Test
    void lessonWithoutTheExerciseHasNoPractice() {
        assertThat(GuidedPracticeBlanks.extract("## 1. Giải thích\nKhông có bài tập.")).isEmpty();
        assertThat(GuidedPracticeBlanks.extract(null)).isEmpty();
    }
}
