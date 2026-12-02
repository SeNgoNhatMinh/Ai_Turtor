package com.ragapi.harness.memory;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LearningMemoryTextTest {

    @Test
    void appPromptsAreNotStudentQuestions() {
        assertThat(LearningMemoryText.studentQuestion(
                "Ôn lại sau câu trả lời chưa đúng.\nHọc sinh đã hoàn thành quiz và có 3 câu trả lời chưa đúng")).isNull();
        assertThat(LearningMemoryText.studentQuestion("Mình điền bài tập có hướng dẫn như sau:\n```\nint x;\n```")).isNull();
        assertThat(LearningMemoryText.studentQuestion("Hãy chấm: nói rõ Đúng hay Chưa đúng")).isNull();
        assertThat(LearningMemoryText.studentQuestion("Câu 1: ...? Các lựa chọn: A. B. C.")).isNull();
    }

    @Test
    void studentQuestionsAreKeptIncludingOnesThatStartWithHay() {
        assertThat(LearningMemoryText.studentQuestion("Hãy giải thích vòng lặp for")).isEqualTo("Hãy giải thích vòng lặp for");
        assertThat(LearningMemoryText.studentQuestion("Đào sâu bài 3: Viết Servlet đầu tiên")).isEqualTo("Viết Servlet đầu tiên");
        assertThat(LearningMemoryText.studentQuestion("Hãy xem giúp em đoạn mã này.")).isEqualTo("Hãy xem giúp em đoạn mã này.");
    }

    @Test
    void studyRequestsBecomeTopicsAndNonTopicsAreDropped() {
        assertThat(LearningMemoryText.studyTopic("Hôm nay tôi muốn học bài cấu trúc điều kiện và rẽ nhánh"))
                .isEqualTo("Cấu trúc điều kiện và rẽ nhánh");
        assertThat(LearningMemoryText.studyTopic("Tôi muốn học về Files")).isEqualTo("Files");
        assertThat(LearningMemoryText.studyTopic("jsp")).isEqualTo("jsp");
        assertThat(LearningMemoryText.studyTopic("Code debugging")).isNull();
        assertThat(LearningMemoryText.studyTopic("Improvement Plan: JPA Relations, Spring Security")).isNull();
        assertThat(LearningMemoryText.studyTopic("Tóm tắt các câu hỏi gần đây")).isNull();
    }
}
