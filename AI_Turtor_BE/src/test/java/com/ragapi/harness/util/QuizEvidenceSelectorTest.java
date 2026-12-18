package com.ragapi.harness.util;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QuizEvidenceSelectorTest {
    @Test
    void reservesEvidenceForEachQuestionInAMultiItemQuiz() {
        String context = "Unrelated publication notes. ".repeat(45)
                + "\n\nPhotosynthesis converts light energy into chemical energy."
                + "\n\nRecursion solves a problem by calling the same procedure on a smaller input."
                + "\n\nOsmosis moves water across a selectively permeable membrane.";

        String selected = QuizEvidenceSelector.selectForItems(context, List.of(
                "What happens during photosynthesis?",
                "How does recursion reduce a problem?",
                "What crosses the membrane during osmosis?"), 1_000);

        assertThat(selected).contains("Photosynthesis converts", "Recursion solves", "Osmosis moves")
                .doesNotContain("Unrelated publication notes. ".repeat(10));
    }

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
