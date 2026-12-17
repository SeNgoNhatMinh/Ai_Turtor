package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuizEvidenceSelectorTest {
    @Test
    void selectsRelevantEvidenceAfterUnrelatedOpening() {
        String context = "Copyright and publishing information. ".repeat(50)
                + "\n\nExpression Language accesses scoped attributes in JSP pages.";

        String selected = QuizEvidenceSelector.select(context,
                "Expression Language accesses scoped attributes", 900);

        assertThat(selected).contains("accesses scoped attributes")
                .doesNotContain("Copyright and publishing information. ".repeat(10))
                .hasSizeLessThanOrEqualTo(900);
    }

    @Test
    void longUnbrokenPassageDoesNotHideRelevantEnding() {
        String context = "Unrelated preface text. ".repeat(90)
                + "A servlet container invokes the service method for requests.";

        String selected = QuizEvidenceSelector.select(context,
                "servlet container invokes service for requests", 900);

        assertThat(selected).contains("servlet container invokes the service method");
    }
}
