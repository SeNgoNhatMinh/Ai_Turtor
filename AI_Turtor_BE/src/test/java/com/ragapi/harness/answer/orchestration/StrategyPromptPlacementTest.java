package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.generation.SupportLevelPrompt;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.behavior.StrategyExperimentService;
import com.ragapi.harness.behavior.StrategyPromptBlock;
import com.ragapi.harness.behavior.TeachingStrategyCatalog;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.util.PromptTokenBudget;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The token budget drops ACTIVE PEDAGOGICAL DIRECTIVES whole when a lesson prompt is too long, and
 * with a normal amount of material it always was: no answer was written in the strategy shown.
 */
class StrategyPromptPlacementTest {

    private final CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
            mock(CourseAnswerGenerationService.class), new CourseAnswerPromptSections(),
            mock(CourseAnswerEvidenceService.class), mock(CanonicalTutorAnswerCacheService.class),
            mock(CourseAnswerResultService.class), mock(AiWorkerTraceService.class), null);

    private static String strategyBlock() {
        TeachingStrategyCatalog strategy = TeachingStrategyCatalog.CONCRETE_TO_ABSTRACT;
        return StrategyPromptBlock.of(new StrategyExperimentService.StrategyChoice(
                strategy.code(), strategy.displayName(), true, "reason", strategy.teachingInstruction()));
    }

    private String prompt(String pedagogicalContext) {
        // About the material of the reported DBI202 overview question (7,670 characters).
        return service.buildPrompt("Tổng quan về hệ thống cơ sở dữ liệu", "Tài liệu. ".repeat(767),
                List.of("DBI202"), "DBI202", "DBI202-01", false, pedagogicalContext, "", "EXPLAIN_CONCEPT",
                false, SupportLevelPrompt.STANDARD, false);
    }

    @Test
    void theStrategySurvivesTheTokenBudgetWithANormalAmountOfMaterial() {
        String prompt = prompt(strategyBlock() + "\n- Teacher note: keep it short.");

        String fitted = PromptTokenBudget.fit(prompt, 5000, 3);

        assertThat(fitted.length()).isLessThan(prompt.length());
        assertThat(fitted).contains(StrategyPromptBlock.HEADER);
        assertThat(fitted.indexOf(StrategyPromptBlock.HEADER))
                .isGreaterThan(fitted.lastIndexOf("STUDENT QUESTION:"));
    }

    @Test
    void theStrategyIsWrittenOnceAfterTheQuestionAndTheOtherDirectivesStayInPlace() {
        String prompt = prompt(strategyBlock() + "\n- Teacher note: keep it short.");

        assertThat(prompt.split(StrategyPromptBlock.HEADER, -1)).hasSize(2);
        String directives = prompt.substring(prompt.indexOf("ACTIVE PEDAGOGICAL DIRECTIVES:"),
                prompt.indexOf("STUDENT LEARNING CONTEXT:"));
        assertThat(directives).contains("- Teacher note: keep it short.");
        assertThat(prompt.substring(prompt.lastIndexOf("STUDENT QUESTION:")))
                .contains("TEACHING STRATEGY:")
                .contains(TeachingStrategyCatalog.CONCRETE_TO_ABSTRACT.teachingInstruction());
    }

    @Test
    void aPromptWithoutAStrategyHasNoStrategySection() {
        String prompt = prompt("- Teacher note: keep it short.");

        assertThat(prompt).doesNotContain("TEACHING STRATEGY:").doesNotContain(StrategyPromptBlock.HEADER);
        assertThat(prompt.stripTrailing()).endsWith("Tổng quan về hệ thống cơ sở dữ liệu");
    }
}
