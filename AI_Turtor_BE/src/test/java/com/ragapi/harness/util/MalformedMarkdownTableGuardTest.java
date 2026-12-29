package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MalformedMarkdownTableGuardTest {
    @Test
    void rejectsMisalignedNotationTable() {
        String answer = """
                ## Ký hiệu
                | Ký hiệu | Hình dạng | Ý nghĩa | | |
                | :--- | :--- | :--- | :--- | :--- |
                | 1 | Đường đơn | Một | | |
                | **< | Mũi tên | Một-một | Bắt buộc |
                """;

        assertTrue(MalformedMarkdownTableGuard.hasMalformedTable(answer));
    }

    @Test
    void keepsValidTableAndCodeSamples() {
        assertFalse(MalformedMarkdownTableGuard.hasMalformedTable("""
                | Ký hiệu | Ý nghĩa |
                | --- | --- |
                | A | Giá trị A |
                """));
        assertFalse(MalformedMarkdownTableGuard.hasMalformedTable("""
                ```markdown
                | A | B |
                | x |
                ```
                """));
        assertFalse(MalformedMarkdownTableGuard.hasMalformedTable("""
                | Biểu thức | Ý nghĩa |
                | --- | --- |
                | `a | b` | Phép hợp tập hợp |
                """));
    }
}
