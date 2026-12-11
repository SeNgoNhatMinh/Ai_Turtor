package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.util.GroundingPromptRules;
import com.ragapi.harness.util.PromptTokenBudget;
import com.ragapi.harness.util.VietnameseOutputEnforcer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression for H3 (Phase 1): with the default 5000-token budget and 8000 characters of material,
 * the Worker 1 prompt used to reach the provider with none of its grounding rules.
 */
class WorkerOnePromptIntegrityTest {

    private static final int DEFAULT_MAX_INPUT_TOKENS = 5000;
    private static final int DEFAULT_BUDGET_CHARS = DEFAULT_MAX_INPUT_TOKENS * 2;

    @ParameterizedTest(name = "{0}, {1} chars of material, history={2}")
    @CsvSource({
            "EXPLAIN_CONCEPT, 2000, false", "EXPLAIN_CONCEPT, 4000, false", "EXPLAIN_CONCEPT, 6000, false",
            "EXPLAIN_CONCEPT, 8000, false", "EXPLAIN_CONCEPT, 8000, true",
            "LESSON_TEACH, 2000, false", "LESSON_TEACH, 8000, false", "LESSON_TEACH, 8000, true"
    })
    void groundingRulesQuestionAndMaterialSurviveTheDefaultBudget(String mode, int materialChars, boolean history) {
        String prompt = VietnameseOutputEnforcer.wrapPrompt(WorkerOnePromptFixture.build(mode, materialChars, history));

        String sent = PromptTokenBudget.fit(prompt, DEFAULT_MAX_INPUT_TOKENS);

        assertTrue(sent.length() <= DEFAULT_BUDGET_CHARS, "over budget: " + sent.length());
        assertTrue(sent.contains(GroundingPromptRules.BLOCK.strip()), "grounding rules were shortened");
        assertTrue(sent.contains("STUDENT QUESTION:\n" + WorkerOnePromptFixture.QUESTION));
        assertTrue(sent.contains("MANDATORY VIETNAMESE OUTPUT"));
        String material = sent.substring(sent.indexOf("COURSE MATERIAL CONTEXT:"), sent.indexOf("STUDENT QUESTION:"));
        assertTrue(material.length() >= Math.min(materialChars, 3000), "material cut below its floor: " + material.length());
        // Teaching-style guidance goes before the material does.
        if (material.contains("[...]")) {
            assertTrue(!sent.contains("PERSONALIZED TUTORING:") && !sent.contains("CHATGPT-LIKE READABILITY:"));
        }
    }

    /**
     * At the measured 3 characters per token, a full 8,000-character material fits once the
     * lesson-format rules are shortened; it is not cut while those rules are still long.
     */
    @ParameterizedTest(name = "{0}, history={1}")
    @CsvSource({"EXPLAIN_CONCEPT,false", "EXPLAIN_CONCEPT,true", "LESSON_TEACH,false", "LESSON_TEACH,true"})
    void theWholeMaterialIsKeptBeforeFormatRulesAtThreeCharactersPerToken(String mode, boolean history) {
        String prompt = VietnameseOutputEnforcer.wrapPrompt(WorkerOnePromptFixture.build(mode, 8_000, history));

        String fitted = PromptTokenBudget.fit(prompt, 5_000, 3);

        assertTrue(fitted.length() <= 15_000, "fitted prompt has " + fitted.length() + " chars");
        assertTrue(fitted.contains(GroundingPromptRules.BLOCK));
        assertTrue(fitted.contains(WorkerOnePromptFixture.material(8_000).strip()),
                "material was cut while format rules could still be shortened");
    }
}
