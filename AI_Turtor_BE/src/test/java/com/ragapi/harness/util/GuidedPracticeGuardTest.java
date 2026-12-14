package com.ragapi.harness.util;

import com.ragapi.harness.answer.generation.SupportLevelPrompt;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuidedPracticeGuardTest {

    private static final String LESSON = "## 1. Giải thích khái niệm\nLinux có ba giao diện: shell, thư viện C, system call.\n\n"
            + "## Nguồn tài liệu đã dùng\n- materialId=m1";

    @Test
    void exerciseWrittenForTheLessonReplacesTheGenericTemplate() {
        String written = "## Bài tập có hướng dẫn\n\nĐiền ba giao diện của Linux.\n\n```\n1. ____ nhận lệnh người dùng\n2. Thư viện ____\n```";

        String result = GuidedPracticeGuard.ensure(LESSON, "Linux là gì?", SupportLevelPrompt.STANDARD, written);

        assertThat(result).contains("1. ____ nhận lệnh người dùng").doesNotContain("Ý chính của");
        assertThat(result.indexOf("## Bài tập có hướng dẫn")).isLessThan(result.indexOf("## Nguồn tài liệu đã dùng"));
    }

    @Test
    void exerciseWrittenForTheLessonLosesHintsThatStateTheAnswer() {
        String written = "## Bài tập có hướng dẫn\n\n```\n1. Giao diện nhận lệnh người dùng là ____ (ví dụ: “shell”)\n"
                + "2. Thư viện ____   (gợi ý: “C”)\n```";

        String result = GuidedPracticeGuard.ensure(LESSON, "Linux là gì?", SupportLevelPrompt.STANDARD, written);

        assertThat(result).contains("1. Giao diện nhận lệnh người dùng là ____", "2. Thư viện ____")
                .doesNotContain("“shell”", "“C”", "Ý chính của");
    }

    @Test
    void unsupportedExerciseDoesNotBecomeAGenericTemplate() {
        String result = GuidedPracticeGuard.ensure(LESSON, "Linux là gì?", SupportLevelPrompt.STANDARD,
                "## Bài tập có hướng dẫn\nTải ảnh Tux trên web.");

        assertThat(result).doesNotContain("Bài tập có hướng dẫn", "Ý chính của");
    }

    @Test
    void boldNumberedPracticeHeadingIsRecognised() {
        String answer = "## **3. Bài tập có hướng dẫn**\n\n```\nShell là ____\n```";

        assertThat(GuidedPracticeGuard.hasUsablePractice(answer)).isTrue();
    }
}
