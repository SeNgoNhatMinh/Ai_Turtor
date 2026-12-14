package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The Worker 1 prompt exactly as CourseAnswerGenerationStageService builds it, for prompt-size tests. */
final class WorkerOnePromptFixture {
    static final String QUESTION = "Servlet là gì?";

    private WorkerOnePromptFixture() {
    }

    static String material(int chars) {
        return "A servlet is a Java class that runs inside a web container.\n".repeat(chars / 50 + 1).substring(0, chars);
    }

    static String build(String mode, int contextChars, boolean history) {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        when(orchestrator.executeParallel(anyMap(), any(Duration.class))).thenAnswer(invocation -> {
            Map<String, Supplier<String>> workers = invocation.getArgument(0);
            Map<String, AiWorkerResult<String>> results = new LinkedHashMap<>();
            workers.forEach((id, task) -> {
                try {
                    results.put(id, AiWorkerResult.success(task.get(), 0L));
                } catch (RuntimeException error) {
                    results.put(id, AiWorkerResult.failed("probe", 0L));
                }
            });
            return results;
        });
        when(generation.generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(), any(), anyBoolean()))
                .thenReturn("probe");
        var service = new CourseAnswerGenerationStageService(generation, new CourseAnswerPromptSections(),
                mock(CourseAnswerEvidenceService.class), mock(CanonicalTutorAnswerCacheService.class),
                mock(CourseAnswerResultService.class), mock(AiWorkerTraceService.class), orchestrator);
        String context = material(contextChars);
        String learner = history
                ? "- Recent session history:\n" + "Student: servlet là gì\nTutor: Servlet là một lớp Java chạy trong web container.\n".repeat(6)
                : null;
        var request = CourseAnswerRequest.builder().question(QUESTION).courseId("PRJ301")
                .classId("PRJ301-01").teachingMode(mode).learnerMemoryContext(learner).build();
        var prepared = new CourseAnswerPreparation(request, System.nanoTime(), request.question(), "PRJ301",
                request.question(), List.of(), context, Map.of(), "COURSE_MATERIAL", List.of("PRJ301 textbook"),
                0.9, true, true, false, null);
        try {
            service.generate(prepared);
        } catch (RuntimeException ignored) {
            // Only the prompt handed to Worker 1 is measured.
        }
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(generation, atLeastOnce()).generateWorker1GroundedAnswer(prompt.capture(), anyString(), anyString(),
                anyString(), any(), anyBoolean());
        return prompt.getAllValues().get(0);
    }
}
