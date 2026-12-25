package com.ragapi.harness.practice;

import com.ragapi.harness.util.UnderstandingCheckExtractor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PracticeAnswerKeyTest {

    private static final List<PracticeAnswerKey.Item> KEY = List.of(
            new PracticeAnswerKey.Item(1, "một", List.of("1", "một lần"), "jspInit chạy đúng một lần"),
            new PracticeAnswerKey.Item(2, "jspDestroy", List.of(), "phương thức dọn tài nguyên"));

    @Test
    void keyTravelsHiddenAtTheEndOfTheAnswerAndReadsBack() {
        String answer = PracticeAnswerKey.append("## 1. Bài giảng\nNội dung.", KEY);

        assertThat(answer).startsWith("## 1. Bài giảng\nNội dung.\n\n[//]: # (practice-answer-key:v1:");
        assertThat(PracticeAnswerKey.read(answer)).isEqualTo(KEY);
        assertThat(PracticeAnswerKey.strip(answer)).isEqualTo("## 1. Bài giảng\nNội dung.");
        assertThat(PracticeAnswerKey.payload(answer)).isNotBlank();
        assertThat(PracticeAnswerKey.markerForPayload(PracticeAnswerKey.payload(answer)))
                .isEqualTo(PracticeAnswerKey.marker(KEY));
    }

    @Test
    void appendingAgainReplacesTheOldKey() {
        String once = PracticeAnswerKey.append("Bài giảng", KEY);
        List<PracticeAnswerKey.Item> other = List.of(new PracticeAnswerKey.Item(1, "hai", List.of(), ""));

        String twice = PracticeAnswerKey.append(once, other);

        assertThat(twice.split("practice-answer-key", -1)).hasSize(2);
        assertThat(PracticeAnswerKey.read(twice)).isEqualTo(other);
    }

    @Test
    void answerWithoutKeyIsUnchanged() {
        assertThat(PracticeAnswerKey.append("Bài giảng", List.of())).isEqualTo("Bài giảng");
        assertThat(PracticeAnswerKey.strip("Bài giảng")).isEqualTo("Bài giảng");
        assertThat(PracticeAnswerKey.read("Bài giảng")).isEmpty();
        assertThat(PracticeAnswerKey.markerForPayload(null)).isEmpty();
        assertThat(PracticeAnswerKey.decode("không-phải-base64")).isEmpty();
    }

    @Test
    void studentViewNeverShowsTheKey() {
        String answer = PracticeAnswerKey.append("""
                ## 1. Bài giảng
                Nội dung.

                ## Kiểm tra hiểu
                Q1. Câu hỏi?
                A. Một
                B. Hai
                Đáp án: A
                """, KEY);

        assertThat(UnderstandingCheckExtractor.stripHiddenAnswerMetadata(answer))
                .doesNotContain("practice-answer-key", "[//]: #");
    }

    @Test
    void parsesACompleteKeyInAnyOrderAndRejectsAnIncompleteOne() {
        String reply = """
                ```json
                {"answers":[
                  {"index":2,"expected":"jspDestroy","accept":["jspDestroy()"],"point":"dọn tài nguyên"},
                  {"index":1,"expected":"một","accept":["1"],"point":"một lần"}
                ]}
                ```
                """;

        List<PracticeAnswerKey.Item> key = PracticeAnswerKey.parse(reply, 2);

        assertThat(key).extracting(PracticeAnswerKey.Item::index).containsExactly(1, 2);
        assertThat(key.get(1).accept()).containsExactly("jspDestroy()");
        assertThat(PracticeAnswerKey.parse(reply, 3)).isEmpty();
        assertThat(PracticeAnswerKey.parse("""
                {"answers":[{"index":1,"expected":"một"},{"index":1,"expected":"hai"}]}
                """, 2)).isEmpty();
        assertThat(PracticeAnswerKey.parse("""
                {"answers":[{"index":1,"expected":" "},{"index":2,"expected":"hai"}]}
                """, 2)).isEmpty();
        assertThat(PracticeAnswerKey.parse("không có JSON", 1)).isEmpty();
    }

    @Test
    void derivationPromptTeachesFromTheLessonWithoutRepeatingTheExercise() {
        String lesson = """
                ## 1. Giải thích khái niệm
                jspInit() chạy một lần khi trang JSP được khởi tạo.

                ## 2. Bài tập có hướng dẫn
                ```java
                // jspInit chạy ____ lần
                ```

                ## Kiểm tra hiểu
                Q1. Câu hỏi?
                Đáp án: A
                """;
        GuidedPracticeBlanks.Practice practice = GuidedPracticeBlanks.extract(lesson).orElseThrow();

        String prompt = PracticeAnswerKey.derivationPrompt(practice, lesson);

        assertThat(prompt).contains("exactly 1 answer slot(s)", "// jspInit chạy [[1]] lần",
                "jspInit() chạy một lần khi trang JSP được khởi tạo.");
        assertThat(prompt).doesNotContain("Kiểm tra hiểu", "Đáp án: A", "## 2. Bài tập có hướng dẫn");
    }
}
