package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NumberedAnswerHeadingsTest {

    @Test
    void doesNotStackNumbersTheModelAlreadyWrote() {
        String answer = "## 1. 1. Giải thích khái niệm\nLinux là hệ điều hành.\n\n## 2.1. Ví dụ\nUbuntu.";

        String numbered = NumberedAnswerHeadings.number(answer);

        assertThat(numbered).contains("## 1. Giải thích khái niệm").contains("## 2. Ví dụ");
        assertThat(numbered).doesNotContain("1. 1.");
    }

    @Test
    void keepsHeadingsThatStartWithANumberWord() {
        String numbered = NumberedAnswerHeadings.number("## 3 cách cài Linux\nDùng USB.");

        assertThat(numbered).startsWith("## 1. 3 cách cài Linux");
    }
}
