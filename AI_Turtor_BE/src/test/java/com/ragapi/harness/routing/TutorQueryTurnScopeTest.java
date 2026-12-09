package com.ragapi.harness.routing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TutorQueryTurnScopeTest {

    @Test
    void courseReadingOpensWithTheLecturerCheck() {
        String line = TutorQueryTurn.clarificationLine(
                "Có phải bạn đang muốn hỏi về hệ điều hành Linux không?", "Linux là gì?", "OSG202");

        String answer = TutorQueryTurn.withClarification("## 1. Giải thích khái niệm\nLinux ...", line);

        assertThat(answer).startsWith("> Có phải bạn đang muốn hỏi về hệ điều hành Linux không?\n\n## 1.");
        assertThat(TutorQueryTurn.withClarification(answer, line)).isEqualTo(answer);
    }

    @Test
    void fallsBackToTheCourseReadingWhenTheModelWroteNoSentence() {
        String line = TutorQueryTurn.clarificationLine("  ", "Linux là gì?", "OSG202");

        assertThat(line).startsWith("Có phải bạn đang muốn hỏi: **Linux là gì?**").contains("OSG202");
    }

    @Test
    void outOfScopeReplyInvitesTheStudentToExplainTheLink() {
        assertThat(TutorQueryTurn.outOfScopeMessage("PRJ301"))
                .contains("ngoài phạm vi môn PRJ301")
                .contains("bạn nói rõ thêm");
    }
}
