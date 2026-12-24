package com.ragapi.harness.practice;

import com.ragapi.harness.practice.PracticeGrading.Grade;
import com.ragapi.harness.practice.PracticeGrading.Status;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PracticeGradingTest {

    static final String SECTION = """
            ## 2. Bài tập có hướng dẫn
            ```java
            // jspInit chạy ____ lần (gợi ý: đếm số lần khởi tạo)
            public void ____() { }
            ```""";

    private static final GuidedPracticeBlanks.Practice PRACTICE =
            GuidedPracticeBlanks.extract(SECTION).orElseThrow();

    private static final List<PracticeAnswerKey.Item> KEY = List.of(
            new PracticeAnswerKey.Item(1, "một", List.of("1", "một lần"), "jspInit chạy đúng một lần"),
            new PracticeAnswerKey.Item(2, "jspDestroy", List.of(), "phương thức dọn tài nguyên"));

    /** The hidden review turn exactly as buildFinishedWorkReviewPrompt (frontend) writes it. */
    static String reviewQuestion(String section, List<String> values, boolean quizAllCorrect) {
        List<String> parts = new ArrayList<>();
        parts.add("Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.");
        parts.add("Concept học sinh đã hỏi: jspInit() và jspDestroy() là gì");
        parts.add("Số chỗ cần chấm: " + Math.max(1, values.size()));
        parts.add("Đề bài tập gốc:\n" + section);
        List<String> lines = new ArrayList<>();
        lines.add("Giá trị từng chỗ đã điền:");
        for (int index = 0; index < values.size(); index++) {
            lines.add("- Chỗ " + (index + 1) + ": " + values.get(index));
        }
        parts.add(String.join("\n", lines));
        parts.add("Bài tập có hướng dẫn đã điền:");
        parts.add("Mình điền bài tập có hướng dẫn như sau:\n\n```\n(bản đã điền)\n```");
        parts.add(quizAllCorrect
                ? "Các câu trắc nghiệm đều đúng."
                : "Câu trắc nghiệm chưa đúng:\n- Câu 1: jspDestroy chạy khi nào?\n  Học sinh đã chọn: A\n  Đáp án đúng: B");
        parts.add("Chấm từng chỗ đã điền: Đúng hoặc Chưa đúng. Chỗ sai thì viết lại đúng đoạn đó.");
        return String.join("\n\n", parts);
    }

    @Test
    void readsTheValuesAndTheCountTheStudentScreenSends() {
        String question = reviewQuestion(SECTION, List.of("Một lần", "jspDestroy()"), true);

        assertThat(PracticeGrading.studentValues(question))
                .containsExactly(Map.entry(1, "Một lần"), Map.entry(2, "jspDestroy()"));
        assertThat(PracticeGrading.expectedCount(question)).isEqualTo(2);
        assertThat(PracticeGrading.studentValues("Không có bài nộp")).isEmpty();
        assertThat(PracticeGrading.expectedCount("Không có bài nộp")).isEqualTo(-1);
    }

    @Test
    void decidesMatchesAndPlaceholdersWithoutAModel() {
        Map<Integer, Grade> grades = PracticeGrading.decideWithoutModel(
                KEY, Map.of(1, "Một Lần", 2, "jspDestroy()"), PRACTICE);

        assertThat(grades.values()).extracting(Grade::status).containsExactly(Status.CORRECT, Status.CORRECT);

        Map<Integer, Grade> filler = PracticeGrading.decideWithoutModel(KEY, Map.of(1, "aaa", 2, "..."), PRACTICE);
        assertThat(filler.values()).extracting(Grade::status).containsExactly(Status.EMPTY, Status.EMPTY);
        assertThat(filler.get(1).reason()).contains("đếm số lần khởi tạo").doesNotContain("một");
    }

    @Test
    void leavesFreeWordingToTheJudge() {
        Map<Integer, Grade> grades = PracticeGrading.decideWithoutModel(
                KEY, Map.of(1, "chỉ chạy duy nhất 1 lần lúc khởi tạo", 2, "jspDestroy"), PRACTICE);

        assertThat(grades).containsOnlyKeys(2);
        assertThat(PracticeGrading.judgePrompt(KEY, Map.of(1, "chỉ chạy duy nhất 1 lần lúc khởi tạo"),
                PRACTICE, List.of(1)))
                .contains("expected (from the lesson): một", "also correct: 1 | một lần",
                        "student's answer: chỉ chạy duy nhất 1 lần lúc khởi tạo",
                        "blank in the exercise: // jspInit chạy [[1]] lần")
                .doesNotContain("index 2");
    }

    @Test
    void placeholderNeedsMoreThanAShortAnswer() {
        assertThat(PracticeGrading.isPlaceholder("")).isTrue();
        assertThat(PracticeGrading.isPlaceholder("không biết")).isTrue();
        assertThat(PracticeGrading.isPlaceholder("asdf")).isTrue();
        assertThat(PracticeGrading.isPlaceholder("nnnn")).isTrue();
        assertThat(PracticeGrading.isPlaceholder("111")).isFalse();
        assertThat(PracticeGrading.isPlaceholder("int")).isFalse();
        assertThat(PracticeGrading.isPlaceholder("null")).isFalse();
        assertThat(PracticeGrading.isPlaceholder("không")).isFalse();
    }

    @Test
    void judgementMustCoverEveryPendingBlank() {
        assertThat(PracticeGrading.parseJudgement("""
                {"grades":[{"index":1,"status":"correct","reason":"Đúng ý: chạy một lần."},
                           {"index":7,"status":"INCORRECT","reason":"không được hỏi"}]}
                """, List.of(1)))
                .containsOnlyKeys(1)
                .extractingByKey(1).extracting(Grade::status).isEqualTo(Status.CORRECT);
        assertThat(PracticeGrading.parseJudgement("""
                {"grades":[{"index":1,"status":"CORRECT","reason":""}]}
                """, List.of(1, 2))).isEmpty();
        assertThat(PracticeGrading.parseJudgement("""
                {"grades":[{"index":1,"status":"MAYBE","reason":""}]}
                """, List.of(1))).isEmpty();
    }

    @Test
    void gradingSectionAndTutorFactsKeepTheVerdicts() {
        List<Grade> grades = List.of(
                new Grade(1, Status.CORRECT, "Khớp với đáp án của bài."),
                new Grade(2, Status.INCORRECT, "Bài dùng jspDestroy để dọn tài nguyên."));

        assertThat(PracticeGrading.gradingSection(grades)).isEqualTo("""
                ## 1. Chỗ điền
                - Chỗ 1: Đúng. Khớp với đáp án của bài.
                - Chỗ 2: Chưa đúng. Bài dùng jspDestroy để dọn tài nguyên.""");
        assertThat(PracticeGrading.allCorrect(grades)).isFalse();
        assertThat(PracticeGrading.allCorrect(grades.subList(0, 1))).isTrue();
        assertThat(PracticeGrading.fixedGradesForTutor(grades, KEY, PRACTICE))
                .contains("- Chỗ 2: Chưa đúng — đáp án theo bài: jspDestroy");

        String empty = PracticeGrading.fixedGradesForTutor(
                List.of(new Grade(1, Status.EMPTY, "")), KEY, PRACTICE);
        assertThat(empty).isEqualTo("- Chỗ 1: Chưa điền — gợi ý: đếm số lần khởi tạo");
    }
}
