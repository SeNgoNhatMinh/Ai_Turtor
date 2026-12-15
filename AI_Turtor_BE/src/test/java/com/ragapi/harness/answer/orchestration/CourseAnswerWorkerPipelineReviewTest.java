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
    void tableThatOmitsABlankGetsOneBoundedStructuredRepairBeforeCompletion() {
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
                Concept học sinh đã hỏi: Bắt đầu bài 1: input
                Số chỗ cần chấm: 2
                Đề bài tập gốc: input() trả về ____; đổi số bằng ____().
                Giá trị từng chỗ đã điền:
                - Chỗ 1: str
                - Chỗ 2: int
                Các câu trắc nghiệm đều đúng.
                """;
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question(question).courseId("TEST101").teachingMode("EXPLAIN_CONCEPT")
                .learnerMemoryContext("Bài 1: input\nBài 2: biến số").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, 0L, question,
                "TEST101", question, List.of(), "input returns str; int converts text to an integer", Map.of(),
                "COURSE_MATERIAL", List.of(), 1.0, true, true, false, null);
        when(generation.generateWorker1GroundedAnswer(anyString(), eq(question),
                eq("EXPLAIN_CONCEPT"), anyString(), anyString(), anyBoolean()))
                .thenReturn("## Đánh giá\n| Chỗ | Trạng thái |\n| 2 | Đúng |\n\n## Bài tập có hướng dẫn\nĐiền ____.");
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn("""
                {"grades":[{"index":1,"status":"CORRECT","reason":"input trả về str"},
                {"index":2,"status":"CORRECT","reason":"int chuyển chuỗi sang số nguyên"}]}
                """);

        CourseAnswerWorkerPipeline.Outputs output = new CourseAnswerWorkerPipeline(
                generation, mock(AiWorkerTraceService.class), orchestrator).run(prepared, "prompt", request);

        assertThat(output.answer()).contains("Chỗ 1: Đúng", "Chỗ 2: Đúng", "Bài 2: biến số")
                .doesNotContain("| Chỗ |", "Điền ____");
        assertThat(output.quiz()).isBlank();
        verify(generation, org.mockito.Mockito.times(1)).generateWorkerUtilityAnswer(anyString());
    }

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
                Concept học sinh đã hỏi: Bắt đầu bài 1: print và input
                Số chỗ cần chấm: 1
                Các câu trắc nghiệm đều đúng.
                """;
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question(question).courseId("TEST101").teachingMode("EXPLAIN_CONCEPT")
                .learnerMemoryContext("Bài 1: print và input\nBài 2: biến và kiểu dữ liệu")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, 0L, question,
                "TEST101", question, List.of(), "input returns a string", Map.of(),
                "COURSE_MATERIAL", List.of(), 1.0, true, true, false, null);
        when(generation.generateWorker1GroundedAnswer(anyString(), eq(question),
                eq("EXPLAIN_CONCEPT"), anyString(), eq("Bài 1: print và input\nBài 2: biến và kiểu dữ liệu"), anyBoolean()))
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
                .contains("## Bài tiếp theo", "Bài 2: biến và kiểu dữ liệu")
                .doesNotContain("Đoạn giảng lại", "Điền ____");
        assertThat(output.quiz()).isBlank();
        verify(generation, never()).generateWorkerUtilityAnswer(anyString());
    }
}
