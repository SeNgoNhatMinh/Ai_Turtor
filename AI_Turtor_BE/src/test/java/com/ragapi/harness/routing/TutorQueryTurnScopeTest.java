package com.ragapi.harness.routing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TutorQueryTurnScopeTest {

    @Test
    void askBackWrittenByTheModelOpensTheAnswerOnce() {
        String line = "Có phải bạn đang muốn hỏi về chủ đề X của môn không?";

        String answer = TutorQueryTurn.withClarification("## 1. Giải thích khái niệm\nNội dung ...", line);

        assertThat(answer).startsWith("> " + line + "\n\n## 1.");
        assertThat(TutorQueryTurn.withClarification(answer, line)).isEqualTo(answer);
    }

    @Test
    void refusalComesFromTheModelAndFallsBackOnlyWhenItIsMissing() {
        assertThat(TutorQueryTurn.refusalMessage("Câu này không thuộc môn PRJ301, bạn thử hỏi về Servlet nhé.", "PRJ301"))
                .isEqualTo("Câu này không thuộc môn PRJ301, bạn thử hỏi về Servlet nhé.");
        assertThat(TutorQueryTurn.refusalMessage(" ", "PRJ301")).contains("ngoài phạm vi môn PRJ301");
    }

    @Test
    void unclearReplyComesFromTheModelAndFallsBackOnlyWhenMissing() {
        assertThat(TutorQueryTurn.replyOrFallback("Bạn muốn hỏi về Servlet hay JSP?", "PRJ301"))
                .isEqualTo("Bạn muốn hỏi về Servlet hay JSP?");
        assertThat(TutorQueryTurn.replyOrFallback(null, "PRJ301")).contains("PRJ301");
    }

    @Test
    void practiceUsesTheSelectedLessonInsteadOfReopeningTheCourseOutline() {
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập luyện tập", null,
                null, "Bài 2: Web Container"))
                .isEqualTo("Cho tôi bài tập luyện tập về Bài 2: Web Container");
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập luyện tập", null,
                "Cache Memory", "Bài 2: Web Container"))
                .isEqualTo("Cho tôi bài tập luyện tập về Cache Memory");
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập luyện tập", null,
                null, null)).isNull();
        assertThat(TutorQueryTurn.practiceQuestion("cho tôi bài tập về CPU", null,
                "Cache Memory", null)).isEqualTo("Cho tôi bài tập luyện tập về CPU");
    }
}
