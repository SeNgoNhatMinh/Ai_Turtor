package com.ragapi.harness.behavior;

import com.ragapi.harness.entity.StudentStrategyStats;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrategyExperimentServiceTest {

    private static StudentStrategyStats stats(String code, long uses, long checks, long correct) {
        return StudentStrategyStats.builder().strategyCode(code).uses(uses).checks(checks).correct(correct).build();
    }

    @Test
    void programmingCoursesAlsoTryCodeWalkthrough() {
        assertTrue(StrategyExperimentService.candidatesFor("PRF192")
                .contains(TeachingStrategyCatalog.CODE_WALKTHROUGH));
        assertFalse(StrategyExperimentService.candidatesFor("CEA201")
                .contains(TeachingStrategyCatalog.CODE_WALKTHROUGH));
    }

    @Test
    void codeWalkthroughIsOfferedOnlyForAQuestionAboutCode() {
        assertFalse(StrategyExperimentService.asksAboutCode("Tổng quan về hệ thống cơ sở dữ liệu"));
        assertFalse(StrategyExperimentService.asksAboutCode("Phụ thuộc hàm là gì?"));
        assertFalse(StrategyExperimentService.asksAboutCode("JSP hoạt động như thế nào?"));
        assertTrue(StrategyExperimentService.asksAboutCode("câu lệnh SQL cơ bản và nâng cao"));
        assertTrue(StrategyExperimentService.asksAboutCode("doGet() khác doPost() thế nào?"));
        assertTrue(StrategyExperimentService.asksAboutCode("Giải thích `SELECT * FROM Movies`"));
        assertTrue(StrategyExperimentService.asksAboutCode("Đoạn code này chạy ra gì?"));
    }

    @Test
    void untriedStrategiesAreTriedFirstInCatalogOrder() {
        List<TeachingStrategyCatalog> candidates = StrategyExperimentService.candidatesFor("CEA201");
        Map<String, StudentStrategyStats> stats = new HashMap<>();

        var first = StrategyExperimentService.choose(candidates, stats, new Random(1));
        assertEquals("STEP_BY_STEP", first.code());
        assertTrue(first.exploring());
        assertTrue(first.reason().contains("lần đầu"));

        stats.put("STEP_BY_STEP", stats("STEP_BY_STEP", 1, 1, 1));
        assertEquals("VISUAL_EXAMPLES", StrategyExperimentService.choose(candidates, stats, new Random(1)).code());
    }

    @Test
    void theProvenStrategyWinsMostChoicesButOthersAreStillTried() {
        List<TeachingStrategyCatalog> candidates = StrategyExperimentService.candidatesFor("CEA201");
        Map<String, StudentStrategyStats> stats = new HashMap<>();
        stats.put("STEP_BY_STEP", stats("STEP_BY_STEP", 8, 8, 2));
        stats.put("VISUAL_EXAMPLES", stats("VISUAL_EXAMPLES", 8, 8, 7));
        stats.put("CONCRETE_TO_ABSTRACT", stats("CONCRETE_TO_ABSTRACT", 6, 6, 3));
        stats.put("CONCEPT_COMPARISON", stats("CONCEPT_COMPARISON", 6, 6, 2));

        Random random = new Random(42);
        Map<String, Integer> picks = new HashMap<>();
        for (int i = 0; i < 400; i++) {
            picks.merge(StrategyExperimentService.choose(candidates, stats, random).code(), 1, Integer::sum);
        }

        assertTrue(picks.getOrDefault("VISUAL_EXAMPLES", 0) > 240, "proven strategy dominates: " + picks);
        assertTrue(picks.size() > 1, "weaker strategies are still explored: " + picks);
        var proven = StrategyExperimentService.choose(candidates, Map.of(
                "STEP_BY_STEP", stats("STEP_BY_STEP", 20, 20, 1),
                "VISUAL_EXAMPLES", stats("VISUAL_EXAMPLES", 20, 20, 19),
                "CONCRETE_TO_ABSTRACT", stats("CONCRETE_TO_ABSTRACT", 20, 20, 1),
                "CONCEPT_COMPARISON", stats("CONCEPT_COMPARISON", 20, 20, 1)), new Random(7));
        assertEquals("VISUAL_EXAMPLES", proven.code());
        assertFalse(proven.exploring());
        assertTrue(proven.reason().contains("19/20"));
    }

    @Test
    void strategiesUsedWithoutAnsweredChecksDoNotBlockTheRest() {
        List<TeachingStrategyCatalog> candidates = StrategyExperimentService.candidatesFor("CEA201");
        Map<String, StudentStrategyStats> stats = new HashMap<>();
        candidates.forEach(strategy -> stats.put(strategy.code(), stats(strategy.code(), 3, 0, 0)));

        var choice = StrategyExperimentService.choose(candidates, stats, new Random(3));

        assertTrue(candidates.stream().anyMatch(strategy -> strategy.code().equals(choice.code())));
        assertTrue(choice.exploring());
    }

    @Test
    void summaryMarksTheBestOnlyWithEnoughEvidence() {
        List<TeachingStrategyCatalog> candidates = StrategyExperimentService.candidatesFor("PRF192");
        var thin = StrategyExperimentService.summarize("s1", "PRF192", candidates,
                Map.of("STEP_BY_STEP", stats("STEP_BY_STEP", 2, 2, 2)));
        assertNull(thin.bestCode());
        assertEquals(100, thin.strategies().get(0).successPercent());

        var solid = StrategyExperimentService.summarize("s1", "PRF192", candidates, Map.of(
                "STEP_BY_STEP", stats("STEP_BY_STEP", 4, 4, 1),
                "CODE_WALKTHROUGH", stats("CODE_WALKTHROUGH", 5, 5, 4)));
        assertEquals("CODE_WALKTHROUGH", solid.bestCode());
        assertTrue(solid.strategies().get(0).best());
        assertEquals(80, solid.strategies().get(0).successPercent());
        assertEquals(9, solid.totalChecks());
        assertNull(solid.strategies().get(solid.strategies().size() - 1).successPercent());
    }

    @Test
    void betaSamplesStayInUnitRange() {
        Random random = new Random(5);
        for (int i = 0; i < 100; i++) {
            double sample = StrategyExperimentService.sampleBeta(1 + i % 7, 1 + i % 3, random);
            assertTrue(sample > 0 && sample < 1);
        }
    }

    @Test
    void codeMentorChoosesOnlyCodeFriendlyStrategiesShownInTheCourseTable() {
        assertEquals(List.of(
                        TeachingStrategyCatalog.STEP_BY_STEP,
                        TeachingStrategyCatalog.VISUAL_EXAMPLES,
                        TeachingStrategyCatalog.CONCRETE_TO_ABSTRACT,
                        TeachingStrategyCatalog.CODE_WALKTHROUGH),
                StrategyExperimentService.codeMentorCandidatesFor("CSD201"));
        assertFalse(StrategyExperimentService.codeMentorCandidatesFor("CEA201")
                .contains(TeachingStrategyCatalog.CONCEPT_COMPARISON));
        assertTrue(StrategyExperimentService.candidatesFor("CSD201")
                .containsAll(StrategyExperimentService.codeMentorCandidatesFor("CSD201")));
    }
}
