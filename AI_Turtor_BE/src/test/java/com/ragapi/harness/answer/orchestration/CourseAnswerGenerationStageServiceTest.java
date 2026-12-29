package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.util.StudentFacingMessages;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.function.Supplier;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseAnswerGenerationStageServiceTest {

    @Test
    void malformedTableIsRetriedAsProseBeforePublishing() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidence = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cache = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService results = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generation, new CourseAnswerPromptSections(), evidence, cache, results,
                mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Giải thích quan hệ giữa hai thực thể")
                .courseId("DBI202")
                .classId("DBI202-01")
                .teachingMode("EXPLAIN_CONCEPT")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request, System.nanoTime(), request.question(), request.courseId(), request.question(),
                List.of(), "Quan hệ nhiều-một nối nhiều thực thể ở một phía với tối đa một ở phía kia.",
                Map.of(), "COURSE_MATERIAL", List.of("Main Material"), 0.9,
                true, false, false, null);
        when(generation.generateWorker1GroundedAnswer(anyString(), eq(request.question()),
                eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean())).thenReturn("""
                Quan hệ mô tả cách các thực thể liên kết với nhau theo số lượng cho phép.
                | Ký hiệu | Ý nghĩa | |
                | --- | --- | --- |
                | **< | Một-một |
                """);
        when(generation.generateGroundedQualityFallbackAnswer(contains("Explain the source-supported concepts in prose"),
                eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn("Quan hệ nhiều-một cho phép nhiều thực thể ở một phía liên kết với tối đa một thực thể ở phía kia."
                        + " Đây là cách mô tả số lượng thực thể tham gia vào mối quan hệ.");
        when(evidence.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString())).thenReturn(List.of());
        when(evidence.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidence.buildSourceEvidence(eq(List.of()), eq("DBI202"), eq(Map.of()), anyString())).thenReturn(List.of());

        CourseRagAnswer answer = service.generate(prepared);

        assertTrue(answer.getAnswer().contains("Quan hệ nhiều-một cho phép"));
        assertTrue(!answer.getAnswer().contains("**<"));
        verify(generation).generateGroundedQualityFallbackAnswer(contains("Explain the source-supported concepts in prose"),
                eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
    }

    private AiWorkerOrchestrator inlineWorkerOrchestrator() {
        AiWorkerOrchestrator orchestrator = mock(AiWorkerOrchestrator.class);
        when(orchestrator.executeParallel(anyMap(), org.mockito.ArgumentMatchers.any(Duration.class)))
                .thenAnswer(invocation -> {
                    Map<String, Supplier<String>> workers = invocation.getArgument(0);
                    Map<String, AiWorkerResult<String>> results = new LinkedHashMap<>();
                    workers.forEach((id, task) -> {
                        try {
                            results.put(id, AiWorkerResult.success(task.get(), 0L));
                        } catch (RuntimeException failure) {
                            results.put(id, AiWorkerResult.failed(failure.getClass().getSimpleName(), 0L));
                        }
                    });
                    return results;
                });
        return orchestrator;
    }


    @Test
    void retriesModelInsufficientMaterialClaimAfterGroundingAlreadyPassed() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        ReflectionTestUtils.setField(service, "qualityFallbackEnabled", true);

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Giải thích lệnh continue trong vòng lặp while")
                .courseId("PFP191")
                .classId("PFP191-01")
                .teachingMode("EXPLAIN_CONCEPT")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                request.courseId(),
                request.question(),
                List.of(),
                "Lệnh continue bỏ qua phần còn lại của lần lặp hiện tại.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("Python material"),
                0.92,
                true,
                false,
                false,
                null
        );


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn("[[NOT_IN_MATERIAL]]");
        when(generationService.generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn("Lệnh continue bỏ qua phần còn lại của lần lặp hiện tại và chuyển sang lần lặp kế tiếp.");
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PFP191"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertEquals(false, result.getEscalationRecommended());
        assertTrue(result.getAnswer().startsWith(
                "Lệnh continue bỏ qua phần còn lại của lần lặp hiện tại và chuyển sang lần lặp kế tiếp.\n"));
        assertTrue(result.getAnswer().contains("Bài tập có hướng dẫn"));
        verify(generationService, times(1)).generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
        verify(generationService, times(1)).generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
    }

    @Test
    void lessonTeachRetriesAndDoesNotPersistAResponseWithoutExplanationAndQuiz() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        ReflectionTestUtils.setField(service, "qualityFallbackEnabled", true);

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Bắt đầu bài 3: Cấu trúc điều khiển")
                .courseId("PFP191")
                .classId("PFP191-01")
                .teachingMode("LESSON_TEACH")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                request.courseId(),
                request.question(),
                List.of(),
                "if, while và for là các cấu trúc điều khiển trong Python.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("Main Material"),
                0.9,
                true,
                false,
                false,
                null
        );
        CourseRagAnswer unavailable = CourseRagAnswer.builder()
                .answer(StudentFacingMessages.GENERATION_BUSY)
                .build();


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn("## Giải thích\nNội dung quá ngắn.");
        when(generationService.generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn("## Giải thích\nNội dung vẫn quá ngắn.");
        when(resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("Main Material")))
                .thenReturn(unavailable);

        CourseRagAnswer result = service.generate(prepared);

        assertSame(unavailable, result);
        verify(generationService, times(1)).generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean());
        verify(generationService, times(1)).generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean());
    }

    @Test
    void singlePassConceptExplanationDoesNotStartSecondProviderChain() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Start lesson 3")
                .courseId("PRJ301")
                .classId("PRJ301-01")
                .teachingMode("EXPLAIN_CONCEPT")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                request.courseId(),
                request.question(),
                List.of(),
                "Expression Language replaces scriptlet expressions in JSP pages.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("PRJ301 material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String firstAnswer = "## Explanation\nExpression Language reads scoped values without embedding Java code.";


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(firstAnswer);
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRJ301"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertTrue(result.getAnswer().startsWith(
                "## 1. Explanation\nExpression Language reads scoped values without embedding Java code.\n"));
        assertTrue(result.getAnswer().contains("Bài tập có hướng dẫn"));
        verify(generationService, never()).generateGroundedQualityFallbackAnswer(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void anAnswerTheMaterialDoesNotCoverGoesToTheTeacherWithoutPracticeOrQuiz() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService,
                mock(CanonicalTutorAnswerCacheService.class), resultService, mock(AiWorkerTraceService.class),
                inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("microservices là gì").courseId("PRJ301").classId("PRJ301-01")
                .teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), request.courseId(), request.question(), List.of(),
                "A filter's init method is called when the application starts.", Map.of(), "COURSE_MATERIAL",
                List.of("PRJ301 material"), 0.9, true, false, false, null);
        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn("## Microservices\nMicroservices are built with Spring Boot, Micronaut or Quarkus.");
        when(generationService.verifyGrounding(anyString(), anyString(), anyString()))
                .thenReturn(new CourseAnswerGenerationService.GroundingVerdict(false, List.of(), "{}"));

        service.generate(prepared);

        verify(resultService).blocked(contains("chưa đủ nội dung"), eq(0.0), eq(List.of()), anyString());
        verify(generationService, never()).writeGuidedPractice(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aNotCoveredVerdictIsOverruledWhenTheMaterialNamesTheTopic() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService,
                mock(CanonicalTutorAnswerCacheService.class), resultService, mock(AiWorkerTraceService.class),
                inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").classId("PRJ301-01")
                .teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), request.courseId(), request.question(), List.of(),
                "Servlets inherit from javax.servlet.GenericServlet; HttpServlet responds to HTTP requests.",
                Map.of(), "COURSE_MATERIAL", List.of("PRJ301 material"), 0.9, true, false, false, null);
        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn("## Servlet\nServlet kế thừa GenericServlet; HttpServlet xử lý yêu cầu HTTP từ trình duyệt.");
        when(generationService.verifyGrounding(anyString(), anyString(), anyString()))
                .thenReturn(new CourseAnswerGenerationService.GroundingVerdict(false, List.of(), "{}"));
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRJ301"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        verify(resultService, never()).blocked(contains("chưa đủ nội dung"), eq(0.0), eq(List.of()), anyString());
        assertTrue(result.getAnswer().contains("GenericServlet"));
    }

    @Test
    void theTopicOfAQuestionIsFoundInTheMaterial() {
        String book = "Servlets inherit from javax.servlet.GenericServlet. JSP pages compile to Servlets.";
        assertTrue(CourseAnswerPreparationService.topicInMaterial("servlet là gì vậy?", book));
        assertTrue(!CourseAnswerPreparationService.topicInMaterial("microservices là gì vậy", book));
        assertTrue(!CourseAnswerPreparationService.topicInMaterial("Kiến trúc microservices là gì", book));
    }

    @Test
    void sentencesTheMaterialDoesNotStateAreRemoved() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService,
                mock(CanonicalTutorAnswerCacheService.class), mock(CourseAnswerResultService.class),
                mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Start lesson 3").courseId("PRJ301").classId("PRJ301-01")
                .teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), request.courseId(), request.question(), List.of(),
                "Expression Language replaces scriptlet expressions in JSP pages.", Map.of(), "COURSE_MATERIAL",
                List.of("PRJ301 material"), 0.9, true, false, false, null);
        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn("## Explanation\nExpression Language reads scoped values without embedding Java code. "
                        + "It was invented by Oracle in 1999 for Quarkus.");
        when(generationService.verifyGrounding(anyString(), anyString(), anyString()))
                .thenReturn(new CourseAnswerGenerationService.GroundingVerdict(true,
                        List.of("It was invented by Oracle in 1999 for Quarkus."), "{}"));
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRJ301"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertTrue(result.getAnswer().contains("Expression Language reads scoped values"));
        assertTrue(!result.getAnswer().contains("Quarkus"));
    }

    @Test
    void highSupportKeepsOneTextbookExampleWithoutAnotherProviderChain() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        String guidance = "ACTIVE SUPPORT LEVEL: HIGH_SUPPORT";
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Cấu trúc dữ liệu list/dict/tuple")
                .courseId("PFP191")
                .classId("PFP191-01")
                .teachingMode("EXPLAIN_CONCEPT")
                .pedagogicalContext(guidance)
                .build();
        String context = """
                >>> t = ('a', 'b', 'c')
                >>> t[0]
                'a'
                >>> lst = []
                >>> lst.append(('a', 1))
                """;
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                request.courseId(),
                request.question(),
                List.of(),
                context,
                Map.of(),
                "COURSE_MATERIAL",
                List.of("Python material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String taught = """
                List là danh sách có thể thay đổi.
                ```python
                lst = []
                lst.append(('a', 1))
                ```
                Dòng đầu tạo danh sách rỗng. Dòng sau thêm một tuple vào đúng danh sách đó.
                Tuple không gán lại được sau khi tạo.
                """;


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(taught);
        when(evidenceService.selectAnswerEvidenceChunks(List.of(), request.question(), taught))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PFP191"), eq(Map.of()), eq(taught)))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertEquals(false, result.getEscalationRecommended());
        assertEquals(true, result.getAnswer().contains("lst.append"));
        verify(generationService, never()).generateGroundedQualityFallbackAnswer(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void highSupportKeepsTheFirstLessonWhenTheExampleRetryFails() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        String guidance = "ACTIVE SUPPORT LEVEL: HIGH_SUPPORT";
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Cấu trúc dữ liệu list/dict/tuple")
                .courseId("PFP191")
                .classId("PFP191-01")
                .teachingMode("EXPLAIN_CONCEPT")
                .pedagogicalContext(guidance)
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                request.courseId(),
                request.question(),
                List.of(),
                ">>> t = ('a', 'b', 'c')\n>>> t[0]\n'a'",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("Python material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String firstLesson = """
                List là chuỗi phần tử có thể thêm hoặc xóa. Tuple giữ nguyên sau khi tạo và có thể làm khóa dictionary.
                Dict lưu từng khóa với một giá trị. Ví dụ trong tài liệu tạo tuple t rồi lấy phần tử đầu, sau đó dùng list để sắp xếp các cặp.
                Tài liệu không đủ để chép mọi dòng tương tác trong chương, nhưng ba cấu trúc này đều được giải thích ở trên.
                Sinh viên cần nhớ: append đổi danh sách hiện tại, còn phép cộng tạo danh sách mới. Khóa dictionary phải không đổi.
                """;


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(firstLesson);
        when(generationService.generateGroundedQualityFallbackAnswer(
                contains("HIGH_SUPPORT RECOVERY"), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(StudentFacingMessages.GENERATION_UNAVAILABLE);
        when(evidenceService.selectAnswerEvidenceChunks(List.of(), request.question(), firstLesson))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PFP191"), eq(Map.of()), eq(firstLesson)))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertEquals(false, result.getEscalationRecommended());
        assertEquals(true, result.getAnswer().contains("Tuple giữ nguyên"));
        verify(generationService, times(1)).generateGroundedQualityFallbackAnswer(
                contains("HIGH_SUPPORT RECOVERY"), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
    }

    @Test
    void headingsOnlyWorkerOneAnswerIsRetriedSoStudentDoesNotReceiveQuizOnly() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Tôi muốn tìm hiểu về Theo dõi quá trình")
                .courseId("PRO192")
                .classId("SE1833")
                .teachingMode("EXPLAIN_CONCEPT")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                "PRO192",
                request.question(),
                List.of(),
                "Chương trình Java kết thúc khi mọi thread non-daemon đã kết thúc và các shutdown hook đã hoàn thành.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("Java material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String headingsOnly = """
                ## Theo tài liệu môn học

                ## Nguồn tài liệu đã dùng
                materialId=6aa92c915a97315119973f9e
                """;
        String recoveredLesson = """
                ## Giải thích
                Theo dõi quá trình là việc quan sát vòng đời của các luồng khi chương trình Java chạy.
                Chương trình chỉ kết thúc khi mọi thread non-daemon đã kết thúc và các shutdown hook
                do JVM khởi động cũng đã hoàn thành, nên muốn theo dõi đúng phải phân biệt daemon
                với non-daemon và kiểm tra trạng thái từng luồng trong lúc chương trình vận hành.
                """;


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(headingsOnly);
        when(generationService.generateWorkerUtilityAnswer(anyString()))
                .thenAnswer(invocation -> {
                    String workerPrompt = invocation.getArgument(0);
                    if (workerPrompt.contains("independent assessment checker")) {
                        return "{\"items\":[{\"index\":1,\"valid\":true,"
                                + "\"lessonQuote\":\"mọi thread non-daemon đã kết thúc\","
                                + "\"sourceQuote\":\"mọi thread non-daemon đã kết thúc\","
                                + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}";
                    }
                    return workerPrompt.contains("Worker 2")
                            ? "Q1.\nChương trình Java kết thúc khi nào?\nA. Khi daemon xong\nB. Khi mọi non-daemon kết thúc\nC. Khi gọi System.gc()\nD. Khi có exception\nĐáp án đúng: B\nGiải thích: Theo tài liệu, chương trình kết thúc khi mọi non-daemon đã kết thúc."
                            : "- Theo dõi vòng đời các luồng trong Java\n- Giám sát lỗi bất đồng bộ trong JVM";
                });
        when(generationService.generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(recoveredLesson);
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRO192"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertEquals(true, result.getAnswer().contains("Theo dõi quá trình là việc quan sát"));
        assertEquals(true, result.getAnswer().contains("## Kiểm tra hiểu"));
        verify(generationService, times(1)).generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
    }

    @Test
    void knowledgeCheckRequestIsExplainedBeforeQuiz() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Kiểm tra kiến thức của tôi về Cấu trúc CPU")
                .courseId("CEA201")
                .classId("SE1833")
                .teachingMode("EXPLAIN_CONCEPT")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                "CEA201",
                request.question(),
                List.of(),
                "CPU gồm ALU, đơn vị điều khiển CU và tập thanh ghi. ALU thực hiện phép toán số học và logic; pipeline chia chu kỳ lệnh thành nhiều giai đoạn chồng lấp.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("CEA material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String quizOnly = """
                ## Theo tài liệu môn học
                Câu hỏi: CPU gồm những khối chức năng nào?
                A. ALU và CU
                B. RAM và ROM
                C. Cache và Bus
                D. Màn hình và bàn phím
                Đáp án đúng: A
                Giải thích: Theo tài liệu.
                """;
        String recoveredLesson = """
                ## Giải thích
                CPU là bộ xử lý trung tâm gồm ALU thực hiện phép toán số học và logic,
                đơn vị điều khiển CU điều phối việc nạp và giải mã lệnh, cùng tập thanh ghi
                lưu dữ liệu tạm thời trong lúc xử lý. Pipeline chia chu kỳ lệnh thành nhiều
                giai đoạn chồng lấp nhau để tăng thông lượng xử lý của bộ xử lý.
                """;


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(quizOnly);
        when(generationService.generateWorkerUtilityAnswer(anyString()))
                .thenAnswer(invocation -> {
                    String workerPrompt = invocation.getArgument(0);
                    if (workerPrompt.contains("independent assessment checker")) {
                        return "{\"items\":[{\"index\":1,\"valid\":true,"
                                + "\"lessonQuote\":\"ALU thực hiện phép toán số học và logic\","
                                + "\"sourceQuote\":\"ALU thực hiện phép toán số học và logic\","
                                + "\"optionTruth\":{\"A\":true,\"B\":false,\"C\":false,\"D\":false}}]}";
                    }
                    return workerPrompt.contains("Worker 2")
                            ? "Q1.\nKhối nào thực hiện phép toán số học?\nA. ALU\nB. CU\nC. Thanh ghi\nD. Bus\nĐáp án đúng: A\nGiải thích: ALU thực hiện phép toán số học và logic."
                            : "- Pipeline trong CPU\n- Tập thanh ghi của CPU";
                });
        when(generationService.generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(recoveredLesson);
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("CEA201"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        // Explanation comes first; the quiz is appended only after it.
        assertEquals(true, result.getAnswer().contains("CPU là bộ xử lý trung tâm"));
        assertEquals(true, result.getAnswer().contains("## Kiểm tra hiểu"));
        assertEquals(true, result.getAnswer().indexOf("CPU là bộ xử lý trung tâm")
                < result.getAnswer().indexOf("## Kiểm tra hiểu"));
        verify(generationService, times(1)).generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
    }

    @Test
    void headingsOnlyWorkerOneAnswerIsNotDeliveredAsQuizOnlyWhenRetryAlsoFails() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Tôi muốn tìm hiểu về Theo dõi quá trình")
                .courseId("PRO192")
                .classId("SE1833")
                .teachingMode("EXPLAIN_CONCEPT")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                "PRO192",
                request.question(),
                List.of(),
                "Chương trình Java kết thúc khi mọi thread non-daemon đã kết thúc và các shutdown hook đã hoàn thành.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("Java material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String headingsOnly = """
                ## Theo tài liệu môn học

                ## Nguồn tài liệu đã dùng
                materialId=6aa92c915a97315119973f9e
                """;
        CourseRagAnswer unavailable = CourseRagAnswer.builder()
                .answer(StudentFacingMessages.GENERATION_BUSY)
                .build();


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(headingsOnly);
        when(generationService.generateWorkerUtilityAnswer(anyString()))
                .thenReturn("Q1.\nChương trình Java kết thúc khi nào?\nA. Khi daemon xong\nB. Khi mọi non-daemon kết thúc\nC. Khi gọi System.gc()\nD. Khi có exception\nĐáp án đúng: B\nGiải thích: Theo tài liệu.");
        when(generationService.generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean()))
                .thenReturn(headingsOnly);
        when(resultService.softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("Java material")))
                .thenReturn(unavailable);

        CourseRagAnswer result = service.generate(prepared);

        assertSame(unavailable, result);
        verify(generationService, times(1)).generateGroundedQualityFallbackAnswer(
                anyString(), eq(request.question()), eq("EXPLAIN_CONCEPT"), anyString(), eq(null), anyBoolean());
    }

    @Test
    void lessonWithGuidedPracticeButNoVerifiedQuizIsNotPublished() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidence = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cache = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService results = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generation, new CourseAnswerPromptSections(), evidence, cache, results,
                mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Learn how a linked list works")
                .courseId("CSD203")
                .classId("CSD203-01")
                .teachingMode("LESSON_TEACH")
                .build();
        String source = "A singly linked list has nodes. Each node stores a value and a next reference. "
                + "The final node has a null next reference.";
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request, System.nanoTime(), request.question(), "CSD203", request.question(),
                List.of(), source, Map.of(), "COURSE_MATERIAL", List.of("Main Material"),
                0.9, true, false, false, null);
        String lesson = "## 1. Linked lists\nA singly linked list has nodes. Each node stores a value "
                + "and a next reference. The final node has a null next reference. "
                + "The next reference connects the nodes in order.";
        CourseRagAnswer unavailable = CourseRagAnswer.builder()
                .answer(StudentFacingMessages.GENERATION_BUSY).build();
        when(generation.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn(lesson);
        when(generation.generateWorkerUtilityAnswer(anyString())).thenReturn("");
        when(results.softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("Main Material")))
                .thenReturn(unavailable);

        CourseRagAnswer answer = service.generate(prepared);

        assertSame(unavailable, answer);
        verify(generation, atLeastOnce()).generateWorkerUtilityAnswer(anyString());
        verify(cache, never()).storeRagAnswerAsync(anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void lessonKeepsAllThreeWorkerTwoQuestionsWithoutSecondaryLlmVerdicts() {
        CourseAnswerGenerationService generation = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidence = mock(CourseAnswerEvidenceService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generation, new CourseAnswerPromptSections(), evidence,
                mock(CanonicalTutorAnswerCacheService.class), mock(CourseAnswerResultService.class),
                mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Teach web containers").courseId("WEB101").classId("WEB101-01")
                .teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request, System.nanoTime(), request.question(), "WEB101", request.question(),
                List.of(), "Tomcat runs servlets. Jetty is a web container. A WAR is deployed in webapps.",
                Map.of(), "COURSE_MATERIAL", List.of("Main Material"),
                0.9, true, false, false, null);
        String lesson = "Tomcat runs servlets. Jetty is a web container. "
                + "A WAR is deployed in webapps.";
        String workerTwo = """
                Q1.
                Which runtime runs servlets?
                A. Tomcat
                B. SQL
                C. Python
                D. Redis
                Đáp án đúng: A
                Giải thích: Tomcat runs servlets.

                Q2.
                Which tool is a web container?
                A. Redis
                B. Jetty
                C. SQL
                D. Python
                Đáp án đúng: B
                Giải thích: Jetty is a web container.

                Q3.
                Where is a WAR deployed?
                A. conf
                B. bin
                C. webapps
                D. logs
                Đáp án đúng: C
                Giải thích: A WAR is deployed in webapps.
                """;
        when(generation.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn(lesson);
        when(generation.generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
            String prompt = invocation.getArgument(0);
            return prompt.contains("Worker 2") ? workerTwo : "";
        });

        CourseRagAnswer result = service.generate(prepared);

        assertEquals(3, com.ragapi.harness.util.UnderstandingCheckExtractor
                .extractAll(result.getAnswer()).size());
        verify(generation, never()).generateWorkerUtilityAnswer(contains("independent assessment checker"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"LESSON_TEACH", "EXAM_PRACTICE"})
    void workerTwoRetriesUntilTheReplyIsARealQuiz(String teachingMode) {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService,
                mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Node next trỏ tới đâu")
                .courseId("CSD203")
                .classId("CSD203-01")
                .teachingMode(teachingMode)
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                "CSD203",
                request.question(),
                List.of(),
                "Trong danh sách liên kết đơn, mỗi nút có một tham chiếu next tới nút kế tiếp. "
                        + "Nút cuối có next bằng null.",
                Map.of(),
                "COURSE_MATERIAL",
                List.of("CSD material"),
                0.9,
                true,
                false,
                false,
                null
        );
        String lesson = """
                ## 1. Danh sách liên kết đơn
                Trong danh sách liên kết đơn, mỗi nút chỉ có một tham chiếu next tới nút kế tiếp.
                Nút cuối có next bằng null.
                Nhờ vậy việc chèn hoặc xóa ở đầu danh sách chỉ tốn thời gian hằng số.
                """;
        String quiz = """
                Q1.
                Tham chiếu next của một nút trỏ tới đâu?
                A. Tới chính nó
                B. Tới nút kế tiếp
                C. Tới nút đứng trước
                D. Tới toàn bộ danh sách
                Đáp án đúng: B
                Giải thích: next trỏ tới nút kế tiếp trong danh sách liên kết đơn.
                """;
        String secondQuiz = """
                Q1.
                Ở nút cuối của danh sách liên kết đơn, next có giá trị gì?
                A. Nút đầu
                B. null
                C. Nút đứng trước
                D. Toàn bộ danh sách
                Đáp án đúng: B
                Giải thích: Nút cuối có next bằng null.
                """;


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq(teachingMode), anyString(), eq(null), anyBoolean()))
                .thenReturn(lesson);
        java.util.concurrent.atomic.AtomicInteger quizAttempts = new java.util.concurrent.atomic.AtomicInteger();
        when(generationService.generateWorkerUtilityAnswer(anyString()))
                .thenAnswer(invocation -> {
                    String workerPrompt = invocation.getArgument(0);
                    if (workerPrompt.contains("independent assessment checker")) {
                        if (workerPrompt.contains("Ở nút cuối của danh sách liên kết đơn")) {
                            return "{\"items\":[{\"index\":1,\"valid\":true,"
                                    + "\"lessonQuote\":\"Nút cuối có next bằng null\","
                                    + "\"sourceQuote\":\"Nút cuối có next bằng null\","
                                    + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}";
                        }
                        return "{\"items\":[{\"index\":1,\"valid\":true,"
                                + "\"lessonQuote\":\"tham chiếu next tới nút kế tiếp\","
                                + "\"sourceQuote\":\"tham chiếu next tới nút kế tiếp\","
                                + "\"optionTruth\":{\"A\":false,\"B\":true,\"C\":false,\"D\":false}}]}";
                    }
                    if (workerPrompt.contains("Worker 2")) {
                        quizAttempts.incrementAndGet();
                        return "Access denied";
                    }
                    if (workerPrompt.contains("Write ONE short multiple-choice question")) return quiz;
                    if (workerPrompt.contains("NEW multiple-choice question(s)")) return secondQuiz;
                    return "- So sánh danh sách liên kết đơn và kép\n- Khi nào nên dùng mảng thay vì linked list";
                });
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("CSD203"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertEquals(true, result.getAnswer().contains("## Kiểm tra hiểu"));
        assertEquals(true, result.getAnswer().contains("Đáp án đúng: B"));
        assertEquals(true, result.getAnswer().contains("Q2."));
        assertEquals(2, com.ragapi.harness.util.UnderstandingCheckExtractor
                .extractAll(result.getAnswer()).size());
        assertEquals(false, result.getAnswer().contains("chưa đủ 3 câu hỏi"));
        assertEquals(true, result.getAnswer().contains("## Học chuyên sâu"));
        verify(generationService, times(1)).generateWorkerUtilityAnswer(contains("Worker 2"));
        assertEquals(1, quizAttempts.get());
        verify(generationService, atLeastOnce()).generateWorkerUtilityAnswer(
                contains("Write ONE short multiple-choice question"));
        verify(generationService, times(1)).generateWorkerUtilityAnswer(contains("Worker 3"));
    }

    @org.junit.jupiter.api.Test
    void sharedStrategyInstructionLeadsThePedagogicalContext() {
        CourseAnswerRequest shared = CourseAnswerRequest.builder()
                .question("JVM là gì?").courseId("CEA201")
                .teachingStrategyCode("STEP_BY_STEP")
                .teachingStrategyInstruction("PRIMARY STRATEGY: step by step")
                .build();
        assertEquals("PRIMARY STRATEGY: step by step",
                CourseAnswerGenerationStageService.withStrategyInstruction(shared));

        CourseAnswerRequest both = CourseAnswerRequest.builder()
                .question("JVM là gì?").courseId("CEA201")
                .pedagogicalContext("- keep it short")
                .teachingStrategyInstruction("PRIMARY STRATEGY: step by step")
                .build();
        assertEquals("PRIMARY STRATEGY: step by step\n- keep it short",
                CourseAnswerGenerationStageService.withStrategyInstruction(both));

        CourseAnswerRequest none = CourseAnswerRequest.builder()
                .question("JVM là gì?").courseId("CEA201").pedagogicalContext("- keep it short").build();
        assertEquals("- keep it short", CourseAnswerGenerationStageService.withStrategyInstruction(none));
    }
}
