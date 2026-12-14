package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SourceExampleAttributionTest {
    @Test
    void labelsGeneratedCodeAcrossSubjectsWithoutChangingSourceCode() {
        String lesson = "Giải thích.\n\n```java\nNode first = new Node();\n```";
        assertThat(SourceExampleAttribution.labelGeneratedCode(lesson, "A node stores data."))
                .contains("Ví dụ bổ sung do AI tạo")
                .contains("```java\nNode first = new Node();\n```");
        assertThat(SourceExampleAttribution.labelGeneratedCode(lesson,
                "The source gives:\nNode first = new Node();"))
                .isEqualTo(lesson);
        String chemistry = "```text\nH2O -> H+ + OH-\n```";
        assertThat(SourceExampleAttribution.labelGeneratedCode(chemistry, "Water is a compound."))
                .contains("Ví dụ bổ sung do AI tạo");
        String indented = "- Mã minh họa:\n  ```java\n  Node created = new Node();\n  ```";
        assertThat(SourceExampleAttribution.labelGeneratedCode(indented, "A node has data."))
                .contains("Ví dụ bổ sung do AI tạo");
        String prose = "Ví dụ: thêm JFK vào danh sách sân bay.";
        assertThat(SourceExampleAttribution.labelGeneratedCode(prose, "The list contains LAX and MSP."))
                .contains("Ví dụ bổ sung do AI tạo");
    }
}
