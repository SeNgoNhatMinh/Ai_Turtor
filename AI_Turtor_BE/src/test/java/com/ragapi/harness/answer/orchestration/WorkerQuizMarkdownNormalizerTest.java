package com.ragapi.harness.answer.orchestration;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerQuizMarkdownNormalizerTest {

    @Test
    void splitsInlineOptionsAndAnswerLabelsOntoOwnLines() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown("""
                Q1. Khi nào nên dùng encodeURL? A. redirect B. forward C. body D. cookie Đáp án đúng: B Giải thích: forward nội bộ.
                Q2. encodeRedirectURL dùng khi nào? A. forward B. redirect C. header D. query Đáp án đúng: B Giải thích: khi redirect.
                """);

        assertThat(normalized).contains(
                "Q1.\n",
                "\nA. redirect\n",
                "\nB. forward\n",
                "\nĐáp án đúng: B\n",
                "\nGiải thích: forward nội bộ.",
                "Q2.\n"
        );
        assertThat(normalized).doesNotContain("A. redirect B. forward");
    }

    @Test
    void leavesALetterInsideTheQuestionSentenceAlone() {
        // Worker 2 output from 2026-12-08: "tài nguyên B. P2" is part of the question.
        String raw = """
                Q3.
                Giả sử một hệ thống có hai tiến trình, P1 và P2. P1 yêu cầu tài nguyên A, sau đó yêu cầu tài nguyên B. P2 yêu cầu tài nguyên B, sau đó yêu cầu tài nguyên A. Điều này mô tả một tình huống nào?
                A. Một ví dụ về hệ thống hoạt động hiệu quả.
                B. Một ví dụ về deadlock.
                C. Một ví dụ về hệ thống có độ tin cậy cao.
                D. Một ví dụ về hệ thống có tính mở rộng cao.
                Đáp án đúng: B
                Giải thích: Hai tiến trình chờ nhau.
                """;

        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(raw);

        assertThat(normalized).contains(
                "tài nguyên B. P2 yêu cầu tài nguyên B, sau đó yêu cầu tài nguyên A. Điều này mô tả một tình huống nào?\n"
                        + "A. Một ví dụ về hệ thống hoạt động hiệu quả.\n");
    }

    @Test
    void keepsAnOptionThatEndsWithALetterOnItsOwnLine() {
        // "... A trước rồi đến B." must not swallow the next option onto its line.
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown("""
                Q1.
                Biện pháp nào hiệu quả nhất?
                A. Ưu tiên P1.
                B. Yêu cầu tài nguyên theo thứ tự cố định: A trước rồi đến B.
                C. Cho phép P1 giữ A trong khi chờ B.
                D. Tự động giải phóng B.
                Đáp án đúng: B
                """);

        assertThat(normalized).contains(
                "\nB. Yêu cầu tài nguyên theo thứ tự cố định: A trước rồi đến B.\nC. Cho phép P1 giữ A trong khi chờ B.\n");
        assertThat(normalized).doesNotContain("B. C.");
    }

    @Test
    void splitsInlineOptionsThatFollowALetterInTheQuestion() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(
                "Q1. P1 giữ tài nguyên B. P2 giữ A. Đây là gì? A. Deadlock B. Starvation C. Livelock D. Race");

        assertThat(normalized).contains(
                "P1 giữ tài nguyên B. P2 giữ A. Đây là gì?\nA. Deadlock\nB. Starvation\nC. Livelock\nD. Race");
    }

    @Test
    void expandsLiteralEscapedNewlines() {
        String normalized = CourseAnswerWorkerPipeline.normalizeWorkerQuizMarkdown(
                "Q1. hỏi?\\nA. một\\nB. hai\\nĐáp án đúng: B\\nGiải thích: ok"
        );
        assertThat(normalized).contains("\nA. một\n", "\nĐáp án đúng: B\n");
    }
}
