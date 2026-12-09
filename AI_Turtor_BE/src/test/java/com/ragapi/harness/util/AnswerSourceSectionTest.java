package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnswerSourceSectionTest {

    @Test
    void inventedSourcesAreReplacedByTheRetrievedMaterials() {
        String answer = """
                ## 1. Giải thích khái niệm
                Linux là một bản sao UNIX nguồn mở.

                ## 4. Nguồn tài liệu đã dùng
                - "Linux Tux mascot" – Wikipedia, https://en.wikipedia.org/wiki/Tux
                - Wikimedia Commons

                ## Bài tập có hướng dẫn
                Điền vào chỗ trống.
                """;

        String result = AnswerSourceSection.replace(answer, List.of("materialId=osg-ch10"));

        assertThat(result).doesNotContain("wikipedia").doesNotContain("Wikimedia");
        assertThat(result).contains("## Bài tập có hướng dẫn\nĐiền vào chỗ trống.");
        assertThat(result).endsWith("## Nguồn tài liệu đã dùng\n- materialId=osg-ch10");
    }

    @Test
    void boldOnlySourceTitleIsAlsoRemoved() {
        String answer = "Linux là hệ điều hành.\n\n**Nguồn tài liệu đã dùng:**\n- https://example.com";

        String result = AnswerSourceSection.replace(answer, List.of());

        assertThat(result).isEqualTo("Linux là hệ điều hành.");
    }

    @Test
    void sectionInsideACodeFenceIsKept() {
        String answer = "```\n## Nguồn tài liệu đã dùng\n```";

        assertThat(AnswerSourceSection.remove(answer)).isEqualTo(answer);
    }
}
