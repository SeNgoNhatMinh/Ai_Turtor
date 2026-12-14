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

    /** The ask-back says the course covers the topic; it must not sit above "chưa đủ nội dung". */
    @Test
    void theAskBackIsOnlyShownAboveALesson() {
        com.ragapi.dto.CourseRagAnswer escalation = com.ragapi.dto.CourseRagAnswer.builder()
                .answer("Tài liệu hiện có của môn PRJ301 chưa đủ nội dung để trả lời chắc chắn. "
                        + "Câu hỏi sẽ được chuyển cho giáo viên/mentor phụ trách.")
                .escalationRecommended(true).groundingType("NONE").build();
        com.ragapi.dto.CourseRagAnswer busy = com.ragapi.dto.CourseRagAnswer.builder()
                .answer("Tôi chưa soạn xong ý này từ tài liệu. Bạn bấm Thử lại giúp tôi, hoặc hỏi gọn hơn một ý nhé.")
                .escalationRecommended(false).groundingType("NONE").build();
        com.ragapi.dto.CourseRagAnswer lesson = com.ragapi.dto.CourseRagAnswer.builder()
                .answer("## 1. Giải thích khái niệm\nServlet là một lớp Java xử lý yêu cầu HTTP.")
                .escalationRecommended(false).groundingType("COURSE_MATERIAL").build();
        com.ragapi.dto.CourseRagAnswer roadmap = com.ragapi.dto.CourseRagAnswer.builder()
                .answer("Lộ trình: Bài 1, Bài 2")
                .answerStatus(com.ragapi.dto.AnswerStatus.ROADMAP)
                .escalationRecommended(false).groundingType("COURSE_MATERIAL").build();

        assertThat(TutorQueryTurn.answerTeaches(escalation)).isFalse();
        assertThat(TutorQueryTurn.answerTeaches(busy)).isFalse();
        assertThat(TutorQueryTurn.answerTeaches(lesson)).isTrue();
        assertThat(TutorQueryTurn.answerTeaches(roadmap)).isFalse();
        assertThat(TutorQueryTurn.answerTeaches(null)).isFalse();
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
}
