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
    void numbersInsideBoldHeadingsAreNotStacked() {
        String answer = "## **1. Giải thích khái niệm**\nLinux là hệ điều hành.\n\n"
                + "## **2) Ví dụ thực tế**\nUbuntu.\n\n## **4. Nguồn tài liệu đã dùng**\n- materialId=m1";

        String numbered = NumberedAnswerHeadings.number(answer);

        assertThat(numbered).contains("## 1. Giải thích khái niệm")
                .contains("## 2. Ví dụ thực tế")
                .contains("## Nguồn tài liệu đã dùng")
                .doesNotContain("1. 1.")
                .doesNotContain("4. Nguồn");
    }

    @Test
    void keepsHeadingsThatStartWithANumberWord() {
        String numbered = NumberedAnswerHeadings.number("## 3 cách cài Linux\nDùng USB.");

        assertThat(numbered).startsWith("## 1. 3 cách cài Linux");
    }
}
