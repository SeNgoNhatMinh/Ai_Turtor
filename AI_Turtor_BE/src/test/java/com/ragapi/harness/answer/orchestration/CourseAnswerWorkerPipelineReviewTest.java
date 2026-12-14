package com.ragapi.harness.answer.orchestration;

import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.model.CourseAnswerRequest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseAnswerWorkerPipelineReviewTest {

    @Test
    void correctFinishedWorkDoesNotLaunchAnotherQuizOrExercise() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        when(orchestrator.executeParallel(anyMap(), any(Duration.class))).thenAnswer(call -> {
            Map<String, Supplier<String>> jobs = call.getArgument(0);
            Map<String, AiWorkerResult<String>> done = new LinkedHashMap<>();
            jobs.forEach((id, job) -> done.put(id, AiWorkerResult.success(job.get(), 0L)));
            return done;
        });
        String question = """
                Học sinh đã nộp cả bài tập có hướng dẫn và quiz. Hãy sửa bài.
                Concept học sinh đã hỏi: Hàm input nhận dữ liệu thế nào?
                Các câu trắc nghiệm đều đúng.
                """;
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question(question).courseId("TEST101").teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, 0L, question,
                "TEST101", question, List.of(), "input returns a string", Map.of(),
                "COURSE_MATERIAL", List.of(), 1.0, true, true, false, null);
        when(generation.generateWorker1GroundedAnswer(anyString(), eq(question),
                eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn("""
                        ## 1. Chỗ điền
                        - Chỗ 1: Đúng. Em dùng input đúng theo bài.
                        ## 3. Giảng lại theo concept đã hỏi
                        Đoạn giảng lại không cần thiết.
                        ## Bài tập có hướng dẫn
                        Điền ____.
                        """);

        CourseAnswerWorkerPipeline.Outputs output = new CourseAnswerWorkerPipeline(
                generation, mock(AiWorkerTraceService.class), orchestrator).run(prepared, "prompt", request);

        assertThat(output.answer()).contains("Chỗ 1: Đúng")
                .doesNotContain("Đoạn giảng lại", "Điền ____");
        assertThat(output.quiz()).isBlank();
        verify(generation, never()).generateWorkerUtilityAnswer(anyString());
    }
}
