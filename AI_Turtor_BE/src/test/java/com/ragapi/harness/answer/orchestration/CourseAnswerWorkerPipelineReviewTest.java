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
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseAnswerWorkerPipelineReviewTest {

    @Test
    void remediationWaitsOnlyForAnswerAndRecheckQuiz() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        List<List<String>> stages = new java.util.ArrayList<>();
        when(orchestrator.executeParallel(anyMap(), any(Duration.class))).thenAnswer(call -> {
            Map<String, Supplier<String>> jobs = call.getArgument(0);
            stages.add(List.copyOf(jobs.keySet()));
            Map<String, AiWorkerResult<String>> done = new LinkedHashMap<>();
            jobs.forEach((id, job) -> done.put(id, AiWorkerResult.success(job.get(), 0L)));
            return done;
        });
        String question = "Ôn lại sau câu trả lời chưa đúng. JDBC dùng để làm gì?";
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question(question).courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, 0L, question,
                "PRJ301", question, List.of(), "JDBC kết nối Java với cơ sở dữ liệu.", Map.of(),
                "COURSE_MATERIAL", List.of(), 1.0, true, true, true, null);
        when(generation.generateWorker1GroundedAnswer(anyString(), eq(question),
                eq("EXPLAIN_CONCEPT"), anyString(), any(), anyBoolean()))
                .thenReturn("## 1. Chẩn đoán lỗi sai\nEm nhầm JDBC với trình duyệt.\n"
                        + "## 2. Giảng lại dễ hiểu\n### Giải thích khái niệm (Conceptual Explanation)\n"
                        + "JDBC giúp Java làm việc với cơ sở dữ liệu.\n"
                        + "### Minh họa trực quan (Visual Representation)\nJava → JDBC → cơ sở dữ liệu.");
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn("""
                Câu hỏi: JDBC giúp Java kết nối với thành phần nào?
                A. Cơ sở dữ liệu
                B. Trình duyệt
                C. Bàn phím
                Đáp án: A
                Giải thích: JDBC kết nối Java với cơ sở dữ liệu.
                """);

        CourseAnswerWorkerPipeline.Outputs output = new CourseAnswerWorkerPipeline(
                generation, mock(AiWorkerTraceService.class), orchestrator).run(prepared, "prompt", request);

        assertThat(stages).containsExactly(List.of("worker-1"), List.of("worker-2"));
        assertThat(output.quiz()).contains("JDBC giúp Java");
        assertThat(output.deepStudy()).isBlank();
        verify(generation).generateWorker1GroundedAnswer(argThat(prompt ->
                prompt.contains("### Giải thích khái niệm (Conceptual Explanation)")
                        && prompt.contains("### Minh họa trực quan (Visual Representation)")
                        && prompt.contains("Ví dụ minh họa do AI tạo (dựa trên tài liệu)")),
                eq(question), eq("EXPLAIN_CONCEPT"), anyString(), any(), eq(false));
        verify(generation).generateWorkerUtilityAnswer(argThat(prompt ->
                prompt.contains("Test transfer to a small concrete situation")
                        && prompt.contains("Use different literal values in a short scenario")
                        && !prompt.contains("Do not introduce a new example, operation")));
    }

    @Test
    void legacyRiscReviewRepairsTheTableUsingTheOriginalLessonEvidence() {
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
                Concept học sinh đã hỏi: Bắt đầu bài 1: Giới thiệu
                Bài tập có hướng dẫn đã điền:
                ```
                1. IBM System/370: Kiến trúc giới thiệu năm 1970.
                2. RISC (Reduced Instruction Set Computer): Một xu hướng kiến trúc.
                ```
                Các câu trắc nghiệm đều đúng.
                """;
        String originalLesson = "ORIGINAL ASSISTANT LESSON FOR PRACTICE REVIEW:\n"
                + "RISC (Reduced Instruction Set Computer): Là một xu hướng kiến trúc.\n"
                + "## Bài tập có hướng dẫn\n2. ____: Một xu hướng kiến trúc.";
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question(question).courseId("CEA201").teachingMode("EXPLAIN_CONCEPT")
                .learnerMemoryContext("Long unrelated memory. ".repeat(300) + originalLesson).build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, 0L, question,
                "CEA201", question, List.of(), "Kiến trúc máy tính và RISC", Map.of(),
                "COURSE_MATERIAL", List.of(), 1.0, true, true, false, null);
        when(generation.generateWorker1GroundedAnswer(anyString(), eq(question),
                eq("EXPLAIN_CONCEPT"), anyString(), anyString(), anyBoolean()))
                .thenReturn("## Đánh giá\n| 1 | Đúng |\n| 2 | Chưa đúng | RISC không được đề cập. |");
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn("""
                {"grades":[{"index":1,"status":"CORRECT","reason":"Đúng theo bài."},
                {"index":2,"status":"CORRECT","reason":"RISC được nêu trong bài giảng gốc."}]}
                """);

        CourseAnswerWorkerPipeline.Outputs output = new CourseAnswerWorkerPipeline(
                generation, mock(AiWorkerTraceService.class), orchestrator).run(prepared, "prompt", request);

        assertThat(output.answer()).contains("Chỗ 1: Đúng", "Chỗ 2: Đúng")
                .doesNotContain("RISC không được đề cập");
        assertThat(output.quiz()).isBlank();
        verify(generation).generateWorkerUtilityAnswer(argThat(prompt ->
                prompt.contains("ORIGINAL ASSISTANT LESSON FOR PRACTICE REVIEW")
                        && prompt.contains("RISC (Reduced Instruction Set Computer)")));
    }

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
