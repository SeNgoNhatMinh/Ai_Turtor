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

    private static com.ragapi.harness.turn.TurnPlan plan(com.ragapi.harness.turn.TutorAction action, boolean probe,
                                                         boolean quiz, boolean shareable,
                                                         com.ragapi.harness.turn.PendingItem respondsTo) {
        return new com.ragapi.harness.turn.TurnPlan("turn-1", action, "JVM", "goal", null, null, "MEDIUM", "next",
                respondsTo, null, null, probe, quiz, false, shareable, 4L, "rules", java.util.List.of());
    }

    /** A planned answer is written under another contract than the previous path's: the two keys never meet. */
    @Test
    void aPlannedAnswerHasItsOwnKeyPerActionAndActivity() {
        String legacy = CanonicalTutorAnswerCacheService.ragKey("CEA201", null, "JVM là gì?", null);
        String explainProbe = CanonicalTutorAnswerCacheService.plannedRagKey("CEA201", null, "JVM là gì?",
                plan(com.ragapi.harness.turn.TutorAction.EXPLAIN, true, false, true, null));
        String explainQuiz = CanonicalTutorAnswerCacheService.plannedRagKey("CEA201", null, "JVM là gì?",
                plan(com.ragapi.harness.turn.TutorAction.EXPLAIN, false, true, true, null));
        String lesson = CanonicalTutorAnswerCacheService.plannedRagKey("CEA201", null, "JVM là gì?",
                plan(com.ragapi.harness.turn.TutorAction.TEACH_LESSON, true, false, true, null));

        org.junit.jupiter.api.Assertions.assertNotEquals(legacy, explainProbe);
        org.junit.jupiter.api.Assertions.assertNotEquals(explainProbe, explainQuiz);
        org.junit.jupiter.api.Assertions.assertNotEquals(explainProbe, lesson);
        assertEquals("tp" + CanonicalTutorAnswerCacheService.TURN_PIPELINE_REVISION + ":EXPLAIN+probe",
                CanonicalTutorAnswerCacheService.turnVariant(plan(com.ragapi.harness.turn.TutorAction.EXPLAIN,
                        true, false, true, null)));
    }

    @Test
    void semanticLookupsNeverCrossBetweenThePreviousPathAndPlannedTurns() {
        com.ragapi.harness.entity.CanonicalTutorAnswer previous = com.ragapi.harness.entity.CanonicalTutorAnswer.builder().build();
        com.ragapi.harness.entity.CanonicalTutorAnswer planned = com.ragapi.harness.entity.CanonicalTutorAnswer.builder()
                .turnVariant("tp1:EXPLAIN+probe").build();

        org.junit.jupiter.api.Assertions.assertTrue(CanonicalTutorAnswerCacheService.sameTurnVariant(previous, null));
        org.junit.jupiter.api.Assertions.assertFalse(CanonicalTutorAnswerCacheService.sameTurnVariant(previous, "tp1:EXPLAIN+probe"));
        org.junit.jupiter.api.Assertions.assertFalse(CanonicalTutorAnswerCacheService.sameTurnVariant(planned, null));
        org.junit.jupiter.api.Assertions.assertFalse(CanonicalTutorAnswerCacheService.sameTurnVariant(planned, "tp1:EXPLAIN+quiz"));
    }

    /** A hint for one student's open question must neither read nor fill the class's shared cache. */
    @Test
    void aTurnThatIsNotShareableNeitherReadsNorWritesTheSharedCache() {
        CanonicalTutorAnswerCacheService cache = org.mockito.Mockito.mock(CanonicalTutorAnswerCacheService.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        com.ragapi.harness.turn.PendingItem open = new com.ragapi.harness.turn.PendingItem(
                com.ragapi.harness.turn.PendingItem.Kind.PROBE, "msg-1#1", "msg-1", 1, "JVM", 3L);
        com.ragapi.harness.turn.TurnPlan hint = plan(com.ragapi.harness.turn.TutorAction.HINT, false, false, true, open);
        com.ragapi.harness.turn.TurnPlan privateExplain = plan(com.ragapi.harness.turn.TutorAction.EXPLAIN, true, false,
                false, null);

        org.junit.jupiter.api.Assertions.assertFalse(hint.shareable(), "a hint is never shareable, whatever was asked");
        org.junit.jupiter.api.Assertions.assertTrue(cache.lookupPlannedRagAnswer("CEA201", null, "JVM là gì?", hint, 0.9,
                java.util.List.of()).isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(cache.lookupPlannedRagAnswer("CEA201", null, "JVM là gì?",
                privateExplain, 0.9, java.util.List.of()).isEmpty());
        // Fields are null in this mock: reaching the store would throw.
        cache.storePlannedRagAnswerAsync("CEA201", null, "JVM là gì?", new com.ragapi.dto.CourseRagAnswer(), hint);
        cache.storePlannedRagAnswerAsync("CEA201", null, "JVM là gì?", new com.ragapi.dto.CourseRagAnswer(),
                privateExplain);
    }
}
