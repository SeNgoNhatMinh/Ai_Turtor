package com.ragapi.harness.review;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CanonicalTutorAnswerCacheServiceTest {

    @Test
    void buildKeyIsStableForSameQuestionRegardlessOfAccents() {
        String first = CanonicalTutorAnswerCacheService.buildKey("CEA201", "CEA201-01", "RAG", "JVM là gì?", null);
        String second = CanonicalTutorAnswerCacheService.buildKey("CEA201", "CEA201-01", "RAG", "jvm la gi", null);
        assertEquals(first, second);
    }

    @Test
    void buildKeyDiffersWhenCourseChanges() {
        String first = CanonicalTutorAnswerCacheService.buildKey("CEA201", null, "RAG", "JVM là gì?", null);
        String second = CanonicalTutorAnswerCacheService.buildKey("PRO192", null, "RAG", "JVM là gì?", null);
        org.junit.jupiter.api.Assertions.assertNotEquals(first, second);
    }

    @Test
    void neutralStrategyKeepsTheOldRagKey() {
        String old = CanonicalTutorAnswerCacheService.buildKey("CEA201", null, "RAG", "JVM là gì?", null);
        assertEquals(old, CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "JVM là gì?", null));
        assertEquals(old, CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "JVM là gì?", " "));
    }

    @Test
    void eachTeachingStrategyGetsItsOwnRagKey() {
        String neutral = CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "JVM là gì?", null);
        String stepByStep = CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "JVM là gì?", "STEP_BY_STEP");
        String visual = CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "JVM là gì?", "VISUAL_EXAMPLES");
        org.junit.jupiter.api.Assertions.assertNotEquals(neutral, stepByStep);
        org.junit.jupiter.api.Assertions.assertNotEquals(stepByStep, visual);
        assertEquals(stepByStep, CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "jvm la gi", "step_by_step"));
    }

    /** Variants cached before the strategy reached the prompt were never written in their strategy. */
    @org.junit.jupiter.api.Test
    void aStrategyVariantIsReusedOnlyWhenWrittenUnderTheCurrentStrategyPrompt() {
        com.ragapi.harness.entity.CanonicalTutorAnswer older = com.ragapi.harness.entity.CanonicalTutorAnswer.builder()
                .teachingStrategy("VISUAL_EXAMPLES").build();
        com.ragapi.harness.entity.CanonicalTutorAnswer current = com.ragapi.harness.entity.CanonicalTutorAnswer.builder()
                .teachingStrategy("VISUAL_EXAMPLES")
                .strategyPromptRevision(CanonicalTutorAnswerCacheService.STRATEGY_PROMPT_REVISION).build();
        com.ragapi.harness.entity.CanonicalTutorAnswer neutral = com.ragapi.harness.entity.CanonicalTutorAnswer.builder().build();

        org.junit.jupiter.api.Assertions.assertFalse(CanonicalTutorAnswerCacheService.sameStrategy(older, "visual_examples"));
        org.junit.jupiter.api.Assertions.assertTrue(CanonicalTutorAnswerCacheService.sameStrategy(current, "visual_examples"));
        org.junit.jupiter.api.Assertions.assertTrue(CanonicalTutorAnswerCacheService.sameStrategy(neutral, null));
        org.junit.jupiter.api.Assertions.assertFalse(CanonicalTutorAnswerCacheService.sameStrategy(current, null));
    }
}
