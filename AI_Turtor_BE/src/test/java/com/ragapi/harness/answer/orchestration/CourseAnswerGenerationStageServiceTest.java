package com.ragapi.harness.answer.orchestration;

import com.ragapi.dto.AnswerProvenance;
import com.ragapi.dto.AnswerStatus;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.answer.grounding.GenerationEvidenceLog;
import com.ragapi.harness.answer.grounding.verification.GenerationEvidence;
import com.ragapi.harness.answer.grounding.verification.VerdictStubs;
import com.ragapi.harness.answer.grounding.verification.VerificationRequest;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.aiworker.AiWorkerResult;
import com.ragapi.harness.model.CourseAnswerRequest;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.behavior.plan.TeachingPlan;
import com.ragapi.service.chat.ChatGenerationGate;
import org.mockito.ArgumentCaptor;
import com.ragapi.harness.util.StudentFacingMessages;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.LinkedHashMap;
import java.util.function.Supplier;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CourseAnswerGenerationStageServiceTest {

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


    /** Every grounding check finds the content covered and fully supported. */
    private static void passesGroundingCheck(CourseAnswerGenerationService generationService) {
        when(generationService.verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.supportedExcept());
    }

    @Test
    void aRefusalFromWorkerOneIsKeptAndGoesToTheTeacherWithoutARetry() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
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

        service.generate(prepared);

        verify(resultService).blocked(contains("chưa đủ nội dung"), eq(0.0), eq(List.of()), anyString(),
                eq(AnswerStatus.INSUFFICIENT_MATERIAL));
        verify(generationService, never()).generateGroundedQualityFallbackAnswer(
                anyString(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any(), anyBoolean());
        verify(generationService, never()).verifyUnits(org.mockito.ArgumentMatchers.any());
        // No quiz or deep-study titles are written for a turn that goes to the teacher.
        verify(generationService, never()).generateWorkerUtilityAnswer(anyString());
        org.mockito.Mockito.verifyNoInteractions(cacheService);
    }

    @Test
    void whenWorkerOneFailsWorkersTwoAndThreeAreNotCalled() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), mock(CourseAnswerEvidenceService.class),
                mock(CanonicalTutorAnswerCacheService.class), resultService, mock(AiWorkerTraceService.class),
                inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Servlet là gì?").courseId("PRJ301").classId("PRJ301-01")
                .teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), request.courseId(), request.question(), List.of(),
                "A servlet is a Java class that handles HTTP requests.", Map.of(), "COURSE_MATERIAL",
                List.of("PRJ301 material"), 0.9, true, false, false, null);
        when(generationService.generateWorker1GroundedAnswer(
                anyString(), anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any(), anyBoolean()))
                .thenReturn(null);

        service.generate(prepared);

        verify(resultService).softUnavailable(anyString(), eq(List.of("PRJ301 material")));
        verify(generationService, never()).generateWorkerUtilityAnswer(anyString());
    }

    @Test
    void lessonTeachRetriesAndDoesNotPersistAResponseWithoutExplanationAndQuiz() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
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
    void singlePassModeReturnsUsableLessonWithoutStartingSecondProviderChain() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService, mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());

        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Start lesson 3")
                .courseId("PRJ301")
                .classId("PRJ301-01")
                .teachingMode("LESSON_TEACH")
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
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn(firstAnswer);
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRJ301"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertTrue(result.getAnswer().startsWith(
                "## 1. Explanation\nExpression Language reads scoped values without embedding Java code."), result.getAnswer());
        assertTrue(!result.getAnswer().contains("Bài tập có hướng dẫn"));
        verify(generationService, never()).generateGroundedQualityFallbackAnswer(
                anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void anAnswerTheMaterialDoesNotCoverGoesToTheTeacherWithoutPracticeOrQuiz() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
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
        when(generationService.verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.notCovered());

        service.generate(prepared);

        verify(resultService).blocked(contains("chưa đủ nội dung"), eq(0.0), eq(List.of()), anyString(),
                eq(AnswerStatus.INSUFFICIENT_MATERIAL));
        verify(generationService, never()).writeGuidedPractice(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aNotCoveredVerdictEscalatesEvenWhenTheMaterialNamesTheTopic() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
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
        when(generationService.verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.notCovered());
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRJ301"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        service.generate(prepared);

        verify(resultService).blocked(contains("chưa đủ nội dung"), eq(0.0), eq(List.of()), anyString(),
                eq(AnswerStatus.INSUFFICIENT_MATERIAL));
        verify(generationService, never()).writeGuidedPractice(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void sentencesTheMaterialDoesNotStateAreRemoved() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService,
                mock(CanonicalTutorAnswerCacheService.class), mock(CourseAnswerResultService.class),
                mock(AiWorkerTraceService.class), inlineWorkerOrchestrator());
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Start lesson 3").courseId("PRJ301").classId("PRJ301-01")
                .teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(),
                request.question(), request.courseId(), request.question(), List.of(),
                "Expression Language replaces scriptlet expressions in JSP pages.", Map.of(), "COURSE_MATERIAL",
                List.of("PRJ301 material"), 0.9, true, false, false, null);
        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn("## Explanation\nExpression Language reads scoped values without embedding Java code. "
                        + "It was invented by Oracle in 1999 for Quarkus.");
        when(generationService.verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.supportedExcept("It was invented by Oracle in 1999 for Quarkus."));
        when(evidenceService.selectAnswerEvidenceChunks(eq(List.of()), eq(request.question()), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(eq(List.of()), eq(Map.of()))).thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(eq(List.of()), eq("PRJ301"), eq(Map.of()), anyString()))
                .thenReturn(List.of());

        CourseRagAnswer result = service.generate(prepared);

        assertTrue(result.getAnswer().contains("Expression Language reads scoped values"));
        assertTrue(!result.getAnswer().contains("Quarkus"));
        assertEquals(AnswerStatus.PARTIAL, result.getAnswerStatus());
    }

    @Test
    void highSupportKeepsOneTextbookExampleWithoutAnotherProviderChain() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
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
                A list can change after it is created; a tuple cannot.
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
        passesGroundingCheck(generationService);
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
                "A list can grow and shrink; a tuple cannot change and can be a dictionary key.\n"
                        + ">>> t = ('a', 'b', 'c')\n>>> t[0]\n'a'",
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
        passesGroundingCheck(generationService);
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
                                + "\"lessonQuote\":\"mọi thread non-daemon đã kết thúc\"}]}";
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
        passesGroundingCheck(generationService);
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
                "CPU gồm ALU, đơn vị điều khiển CU và tập thanh ghi; pipeline chia chu kỳ lệnh thành nhiều giai đoạn chồng lấp.",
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
                                + "\"lessonQuote\":\"ALU thực hiện phép toán số học và logic\"}]}";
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
        passesGroundingCheck(generationService);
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
    void workerTwoRetriesUntilTheReplyIsARealQuiz() {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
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
                .teachingMode("LESSON_TEACH")
                .build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(
                request,
                System.nanoTime(),
                request.question(),
                "CSD203",
                request.question(),
                List.of(),
                "Trong danh sách liên kết đơn, mỗi nút có một tham chiếu next tới nút kế tiếp.",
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


        when(generationService.generateWorker1GroundedAnswer(
                anyString(), eq(request.question()), eq("LESSON_TEACH"), anyString(), eq(null), anyBoolean()))
                .thenReturn(lesson);
        java.util.concurrent.atomic.AtomicInteger quizAttempts = new java.util.concurrent.atomic.AtomicInteger();
        when(generationService.generateWorkerUtilityAnswer(anyString()))
                .thenAnswer(invocation -> {
                    String workerPrompt = invocation.getArgument(0);
                    if (workerPrompt.contains("independent assessment checker")) {
                        return "{\"items\":[{\"index\":1,\"valid\":true,"
                                + "\"lessonQuote\":\"tham chiếu next tới nút kế tiếp\"}]}";
                    }
                    if (workerPrompt.contains("Worker 2")) {
                        return quizAttempts.incrementAndGet() == 1 ? "Access denied" : quiz;
                    }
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
        assertEquals(true, result.getAnswer().contains("## Học chuyên sâu"));
        verify(generationService, times(2)).generateWorkerUtilityAnswer(contains("Worker 2"));
        verify(generationService, times(1)).generateWorkerUtilityAnswer(contains("Worker 3"));
    }

    /** Longer than 400 characters, so a LESSON_TEACH request on it is a pinned lesson. */
    private static final String SERVLET_BOOK = ("Servlets inherit from javax.servlet.GenericServlet. "
            + "HttpServlet responds to HTTP requests with doGet and doPost. "
            + "The container calls init once, then service for each request, and destroy at shutdown.\n\n").repeat(3);

    private record Harness(CourseAnswerGenerationService generation, CourseAnswerResultService results,
                           CanonicalTutorAnswerCacheService cache, CourseAnswerGenerationStageService service,
                           CourseAnswerEvidenceService evidence) {
    }

    private Harness harness() {
        return harness(inlineWorkerOrchestrator());
    }

    private Harness harness(AiWorkerOrchestrator orchestrator) {
        CourseAnswerGenerationService generationService = mock(CourseAnswerGenerationService.class);
        passesGroundingCheck(generationService);
        CourseAnswerEvidenceService evidenceService = mock(CourseAnswerEvidenceService.class);
        when(evidenceService.selectAnswerEvidenceChunks(org.mockito.ArgumentMatchers.any(), anyString(), anyString()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceLabels(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of());
        when(evidenceService.buildSourceEvidence(org.mockito.ArgumentMatchers.any(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyString())).thenReturn(List.of());
        CourseAnswerResultService resultService = mock(CourseAnswerResultService.class);
        CanonicalTutorAnswerCacheService cacheService = mock(CanonicalTutorAnswerCacheService.class);
        CourseAnswerGenerationStageService service = new CourseAnswerGenerationStageService(
                generationService, new CourseAnswerPromptSections(), evidenceService, cacheService, resultService,
                mock(AiWorkerTraceService.class), orchestrator);
        return new Harness(generationService, resultService, cacheService, service, evidenceService);
    }

    private static CourseAnswerPreparation servletQuestion(String mode, String context) {
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").classId("PRJ301-01").teachingMode(mode).build();
        return servletQuestion(request, context, System.nanoTime(), false);
    }

    private static CourseAnswerPreparation servletQuestion(CourseAnswerRequest request, String context,
                                                             long startedNanos, boolean remediation) {
        return new CourseAnswerPreparation(request, startedNanos, request.question(), request.courseId(),
                request.question(), List.of(), context, Map.of(), "COURSE_MATERIAL",
                List.of("PRJ301 material"), 0.9, true, false, remediation, null);
    }

    /** Marks the prompt of the lesson-based quiz check that runs before a quiz is delivered. */
    private static final String QUIZ_CHECKER = "independent assessment checker";

    private static String quizCheck(String lessonQuote) {
        return "{\"items\":[{\"index\":1,\"valid\":true,\"lessonQuote\":\"" + lessonQuote + "\"}]}";
    }

    private static final String SERVLET_LESSON = """
            ## 1. Servlet
            Servlet kế thừa GenericServlet; HttpServlet xử lý yêu cầu HTTP bằng doGet và doPost.
            Container gọi init một lần, gọi service cho từng yêu cầu và gọi destroy khi tắt ứng dụng.
            """;

    @Test
    void independentWorkersStartTogetherAfterVerificationOfTheRecoveredLesson() {
        var executor = Executors.newFixedThreadPool(2);
        try {
            Harness h = harness(new AiWorkerOrchestrator(executor, mock(AiWorkerTraceService.class)));
            when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(),
                    anyString(), org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn("## Servlet");
            when(h.generation().generateGroundedQualityFallbackAnswer(anyString(), anyString(), anyString(),
                    anyString(), org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON
                            + "\nUnverified claim about a different framework.");
            AtomicBoolean lessonChecked = new AtomicBoolean();
            AtomicBoolean activitiesChecked = new AtomicBoolean();
            when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> {
                VerificationRequest check = invocation.getArgument(0);
                if (check.assessCoverage()) {
                    lessonChecked.set(check.renderUnits().contains("GenericServlet"));
                } else {
                    activitiesChecked.set(check.renderUnits().contains("Servlet nhận yêu cầu nào?")
                            && check.renderUnits().contains("Vòng đời của Servlet"));
                }
                return VerdictStubs.supportedExcept("Unverified claim", "Cấu hình WebFlux").answer(invocation);
            });
            CountDownLatch started = new CountDownLatch(2);
            when(h.generation().generateWorkerUtilityAnswer(anyString())).thenAnswer(invocation -> {
                String prompt = invocation.getArgument(0);
                if (prompt.contains(QUIZ_CHECKER)) {
                    return quizCheck("Servlet kế thừa GenericServlet");
                }
                assertTrue(lessonChecked.get(), "follow-up ran before the recovered lesson passed its check");
                assertTrue(prompt.contains("Servlet kế thừa GenericServlet"));
                assertTrue(!prompt.contains("Unverified claim"));
                started.countDown();
                assertTrue(started.await(3, TimeUnit.SECONDS), "the other independent worker did not start");
                return prompt.contains("Worker 2")
                        ? "Q1.\nServlet nhận yêu cầu nào?\nA. HTTP\nB. FTP\nC. DNS\nD. SSH\nĐáp án đúng: A\nGiải thích: HTTP."
                        : "- Vòng đời của Servlet\n- Cấu hình WebFlux nâng cao";
            });

            CourseRagAnswer result = h.service().generate(servletQuestion("LESSON_TEACH", SERVLET_BOOK));

            assertEquals(0, started.getCount());
            assertTrue(activitiesChecked.get());
            assertEquals(AnswerStatus.PARTIAL, result.getAnswerStatus());
            assertTrue(result.getAnswer().contains("Servlet nhận yêu cầu nào?"));
            assertTrue(result.getAnswer().contains("Vòng đời của Servlet"));
            assertFalse(result.getAnswer().contains("WebFlux"));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aRefusalInAPinnedLessonGetsTheBusyMessageWithoutARetry() {
        Harness h = harness();
        ReflectionTestUtils.setField(h.service(), "qualityFallbackEnabled", true);
        CourseAnswerPreparation prepared = servletQuestion("LESSON_TEACH", SERVLET_BOOK);
        CourseRagAnswer busy = CourseRagAnswer.builder().answer(StudentFacingMessages.GENERATION_BUSY).build();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn("[[NOT_IN_MATERIAL]]");
        when(h.results().softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("PRJ301 material"),
                AnswerStatus.INSUFFICIENT_MATERIAL)).thenReturn(busy);

        assertSame(busy, h.service().generate(prepared));
        verify(h.generation(), never()).generateGroundedQualityFallbackAnswer(anyString(), anyString(), anyString(),
                anyString(), org.mockito.ArgumentMatchers.any(), anyBoolean());
    }

    @Test
    void aFailedGroundingCheckGetsTheBusyMessageAndIsNotCached() {
        Harness h = harness();
        CourseAnswerPreparation prepared = servletQuestion("LESSON_TEACH", SERVLET_BOOK);
        CourseRagAnswer busy = CourseRagAnswer.builder().answer(StudentFacingMessages.GENERATION_BUSY).build();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenReturn(VerdictStubs.failed("provider timeout"));
        when(h.results().softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("PRJ301 material"),
                AnswerStatus.VERIFICATION_UNAVAILABLE)).thenReturn(busy);

        assertSame(busy, h.service().generate(prepared));
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        verify(h.generation(), never()).writeGuidedPractice(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.verifyNoInteractions(h.cache());
    }

    @Test
    void aPinnedLessonIsNotDeliveredWhenTheMaterialDoesNotCoverIt() {
        Harness h = harness();
        CourseAnswerPreparation prepared = servletQuestion("LESSON_TEACH", SERVLET_BOOK);
        CourseRagAnswer busy = CourseRagAnswer.builder().answer(StudentFacingMessages.GENERATION_BUSY).build();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.notCovered());
        when(h.results().softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("PRJ301 material"),
                AnswerStatus.INSUFFICIENT_MATERIAL)).thenReturn(busy);

        assertSame(busy, h.service().generate(prepared));
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        org.mockito.Mockito.verifyNoInteractions(h.cache());
    }

    @Test
    void aLessonIsWithheldWhenEveryWriterSawOnlyTruncatedSource() {
        Harness h = harness();
        CourseAnswerPreparation prepared = servletQuestion("LESSON_TEACH", SERVLET_BOOK);
        GenerationEvidenceLog evidenceLog = mock(GenerationEvidenceLog.class);
        when(evidenceLog.forTrace(null)).thenReturn(List.of(new GenerationEvidence(
                "worker-1", "test", "test", SERVLET_BOOK.substring(0, 40), true, "shortened")));
        h.service().setGenerationEvidenceLog(evidenceLog);
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(),
                anyString(), org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        CourseRagAnswer busy = CourseRagAnswer.builder().answer(StudentFacingMessages.GENERATION_BUSY).build();
        when(h.results().softUnavailable(StudentFacingMessages.GENERATION_BUSY,
                List.of("PRJ301 material"), AnswerStatus.INCOMPLETE)).thenReturn(busy);

        assertSame(busy, h.service().generate(prepared));
        verify(h.generation(), never()).verifyUnits(org.mockito.ArgumentMatchers.any());
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        org.mockito.Mockito.verifyNoInteractions(h.cache());
    }

    /** H13: the flagged sentences are never put back, not even in a pinned lesson. */
    @Test
    void aPinnedLessonWithNothingLeftAfterRemovalIsNotDeliveredWithItsFlaggedSentences() {
        Harness h = harness();
        CourseAnswerPreparation prepared = servletQuestion("LESSON_TEACH", SERVLET_BOOK);
        CourseRagAnswer busy = CourseRagAnswer.builder().answer(StudentFacingMessages.GENERATION_BUSY).build();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.supportedExcept(
                        "Servlet kế thừa GenericServlet; HttpServlet xử lý yêu cầu",
                        "Container gọi init một lần, gọi service cho"));
        when(h.results().softUnavailable(StudentFacingMessages.GENERATION_BUSY, List.of("PRJ301 material"),
                AnswerStatus.INCOMPLETE)).thenReturn(busy);

        assertSame(busy, h.service().generate(prepared));
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        org.mockito.Mockito.verifyNoInteractions(h.cache());
    }

    @Test
    void aCheckedAnswerIsCachedAndAnUncheckedOneIsNot() {
        Harness checked = harness();
        when(checked.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        checked.service().generate(servletQuestion("EXPLAIN_CONCEPT", SERVLET_BOOK));
        verify(checked.cache()).storeVerifiedRagAnswerAsync(eq("PRJ301"), eq("PRJ301-01"), eq("servlet là gì"),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        Harness unchecked = harness();
        ReflectionTestUtils.setField(unchecked.service(), "groundingCheckEnabled", false);
        when(unchecked.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        CourseRagAnswer result = unchecked.service().generate(servletQuestion("EXPLAIN_CONCEPT", SERVLET_BOOK));
        assertTrue(result.getAnswer().contains("GenericServlet"));
        org.mockito.Mockito.verifyNoInteractions(unchecked.cache());
    }

    private static RetrievedCourseChunk bookChunk(String id, String content) {
        return new RetrievedCourseChunk(content, 0.8, "prj301-book", "PRJ301", null, "teacher-1",
                "COURSE_SHARED", "PDF", null, null, null, null, null, id, 1, "TEXT");
    }

    /**
     * WP B: a checked lesson cites the chunk its check cited (here the second one retrieved), never
     * a chunk chosen by word overlap, and carries its provenance for the cache.
     */
    @Test
    @SuppressWarnings("unchecked")
    void aCheckedLessonCitesThePassagesItsCheckCited() {
        Harness h = harness();
        RetrievedCourseChunk jspx = bookChunk("c-jspx", "JSPX documents are JSP pages written as well-formed XML.");
        RetrievedCourseChunk lifecycle = bookChunk("c-lifecycle",
                "The container calls init once, then service for each request, and destroy at shutdown.");
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").classId("PRJ301-01").teachingMode("EXPLAIN_CONCEPT").build();
        CourseAnswerPreparation prepared = new CourseAnswerPreparation(request, System.nanoTime(), request.question(),
                "PRJ301", request.question(), List.of(jspx, lifecycle), jspx.content() + "\n" + lifecycle.content(),
                Map.of(), "COURSE_MATERIAL", List.of("PRJ301 material"), 0.9, true, false, false, null);
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn("""
                ## 1. Vòng đời Servlet
                Container gọi init một lần, gọi service cho từng request và gọi destroy khi shutdown.
                """);

        CourseRagAnswer result = h.service().generate(prepared);

        verify(h.evidence(), never()).selectAnswerEvidenceChunks(org.mockito.ArgumentMatchers.any(), anyString(), anyString());
        ArgumentCaptor<List<RetrievedCourseChunk>> cited = ArgumentCaptor.forClass(List.class);
        verify(h.evidence()).buildSourceEvidence(cited.capture(), eq("PRJ301"), org.mockito.ArgumentMatchers.any(), anyString());
        assertEquals(List.of("c-lifecycle"), cited.getValue().stream().map(RetrievedCourseChunk::chunkId).toList());
        AnswerProvenance provenance = result.getProvenance();
        assertEquals(List.of("c-jspx", "c-lifecycle"), provenance.retrievedChunkIds());
        assertEquals(List.of("c-lifecycle"), provenance.citedChunkIds());
        assertEquals(1, provenance.verificationFingerprints().size());
        assertEquals(0, provenance.removedUnits());
        assertTrue(provenance.verifiedAt() != null);
        assertEquals(AnswerStatus.VERIFIED, result.getAnswerStatus());
    }

    @Test
    void anUncheckedAnswerKeepsRetrievalCitationsAndHasNoProvenance() {
        Harness h = harness();
        ReflectionTestUtils.setField(h.service(), "groundingCheckEnabled", false);
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);

        CourseRagAnswer result = h.service().generate(servletQuestion("LESSON_TEACH", SERVLET_BOOK));

        verify(h.evidence()).selectAnswerEvidenceChunks(org.mockito.ArgumentMatchers.any(), anyString(), anyString());
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        verify(h.generation(), never()).writeGuidedPractice(anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any());
        assertTrue(result.getProvenance() == null);
        assertTrue(result.getAnswerStatus() == null);
    }

    @Test
    void aQuizWithAnUnsupportedItemIsDroppedAndTheLessonIsKept() {
        Harness h = harness();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().generateWorkerUtilityAnswer(contains("Worker 2"))).thenReturn("""
                Q1.
                Servlet được Sun công bố vào năm nào?
                A. 1995
                B. 1997
                C. 2001
                D. 2005
                Đáp án đúng: B
                Giải thích: Servlet ra đời năm 1997.
                """);
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.supportedExcept("Servlet được Sun công bố vào năm nào?"));

        CourseRagAnswer result = h.service().generate(servletQuestion("LESSON_TEACH", SERVLET_BOOK));

        verify(h.generation(), times(1)).generateWorkerUtilityAnswer(contains("Worker 2"));
        assertTrue(result.getAnswer().contains("GenericServlet"));
        assertTrue(!result.getAnswer().contains("Bài tập có hướng dẫn"));
        assertTrue(!result.getAnswer().contains("Kiểm tra hiểu"));
        assertTrue(!result.getAnswer().contains("1997"));
    }

    @Test
    void aSeparatelyWrittenExerciseThatFailsTheCheckIsNotReplacedWithAGenericTemplate() {
        Harness h = harness();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().writeGuidedPractice(anyString(), anyString(), anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn("## Bài tập có hướng dẫn\n\n1. Viết servlet dùng Spring Boot WebFlux: ____\n");
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.failingWhen("Spring Boot WebFlux"));

        CourseRagAnswer result = h.service().generate(servletQuestion("LESSON_TEACH", SERVLET_BOOK));

        verify(h.generation()).writeGuidedPractice(contains("Servlet kế thừa GenericServlet"),
                eq("servlet là gì"), contains("HttpServlet"), org.mockito.ArgumentMatchers.any());
        assertTrue(!result.getAnswer().contains("Bài tập có hướng dẫn"));
        assertTrue(!result.getAnswer().contains("WebFlux"));
    }

    @Test
    void ordinaryQuestionGetsAQuizButNoGuidedPractice() {
        Harness h = harness();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(VerdictStubs.supportedExcept());

        CourseRagAnswer result = h.service().generate(servletQuestion("EXPLAIN_CONCEPT", SERVLET_BOOK));

        assertEquals(AnswerStatus.VERIFIED, result.getAnswerStatus());
        assertFalse(result.getAnswer().contains("Bài tập có hướng dẫn"));
        verify(h.generation(), org.mockito.Mockito.atLeastOnce()).verifyUnits(org.mockito.ArgumentMatchers.any());
        // The understanding check is written from the checked lesson.
        verify(h.generation(), org.mockito.Mockito.atLeastOnce()).generateWorkerUtilityAnswer(contains("Worker 2"));
        verify(h.generation(), never()).writeGuidedPractice(anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void cancellationDuringTheLessonCheckStopsTheTurnBeforeAnyActivity() {
        AiWorkerOrchestrator orchestrator = inlineWorkerOrchestrator();
        Harness h = harness(orchestrator);
        AtomicBoolean cancelled = new AtomicBoolean();
        org.mockito.Mockito.doAnswer(invocation -> {
            if (cancelled.get()) throw new ChatGenerationGate.GenerationCancelledException("test-trace");
            return null;
        }).when(orchestrator).checkCancellation();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().verifyUnits(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> {
            cancelled.set(true);
            return VerdictStubs.supportedExcept().answer(invocation);
        });

        assertThrows(ChatGenerationGate.GenerationCancelledException.class,
                () -> h.service().generate(servletQuestion("LESSON_TEACH", SERVLET_BOOK)));
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        org.mockito.Mockito.verifyNoInteractions(h.cache());
    }

    @Test
    void expiredTurnReturnsBusyWithoutCallingProviders() {
        Harness h = harness();
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("servlet là gì").courseId("PRJ301").teachingMode("LESSON_TEACH").build();
        CourseAnswerPreparation prepared = servletQuestion(request, SERVLET_BOOK,
                System.nanoTime() - Duration.ofHours(7).toNanos(), false);
        when(h.results().softUnavailable(StudentFacingMessages.GENERATION_BUSY, prepared.sourceLabels()))
                .thenReturn(CourseRagAnswer.builder().answer(StudentFacingMessages.GENERATION_BUSY).build());

        assertEquals(StudentFacingMessages.GENERATION_BUSY, h.service().generate(prepared).getAnswer());
        verify(h.generation(), never()).generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean());
        verify(h.generation(), never()).generateWorkerUtilityAnswer(anyString());
        org.mockito.Mockito.verifyNoInteractions(h.cache());
    }

    @Test
    void remediationKeepsItsSingleRecheckQuestionAndUsesTheExistingSupportLevel() {
        Harness h = harness();
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Ôn lại sau câu 1 về vòng đời Servlet").courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT")
                .teachingPlan(TeachingPlan.empty("student", "PRJ301", null, "HIGH_SUPPORT")).build();
        when(h.generation().generateWorker1GroundedAnswer(anyString(), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn(SERVLET_LESSON);
        when(h.generation().generateWorkerUtilityAnswer(contains("Create ONE easier")))
                .thenReturn("Câu hỏi: Ai gọi init?\nA. Container\nB. Trình duyệt\nC. Máy khách\n"
                        + "Đáp án: A\nGiải thích: Container gọi init một lần.");
        when(h.generation().generateWorkerUtilityAnswer(contains(QUIZ_CHECKER)))
                .thenReturn(quizCheck("Container gọi init một lần"));

        CourseRagAnswer result = h.service().generate(servletQuestion(request, SERVLET_BOOK, System.nanoTime(), true));

        assertTrue(result.getAnswer().contains("Ai gọi init?"));
        verify(h.generation()).generateWorkerUtilityAnswer(contains("Create ONE easier"));
        verify(h.generation(), never()).generateWorkerUtilityAnswer(contains("Worker 3"));
    }

    @Test
    void workReviewKeepsGradingAndChecksItsNewQuizIndependently() {
        Harness h = harness();
        CourseAnswerRequest request = CourseAnswerRequest.builder()
                .question("Học sinh đã nộp cả bài tập có hướng dẫn và quiz.\nConcept học sinh đã hỏi: Vòng đời Servlet")
                .courseId("PRJ301").teachingMode("EXPLAIN_CONCEPT").build();
        when(h.generation().generateWorker1GroundedAnswer(contains("sửa bài"), anyString(), anyString(), anyString(),
                org.mockito.ArgumentMatchers.any(), anyBoolean())).thenReturn("""
                    ## 1. Chỗ điền
                    - Ô 1. Chưa điền.

                    ## 2. Bài tập có hướng dẫn
                    Container gọi ____ trước khi xử lý yêu cầu.
                    """);
        when(h.generation().generateWorkerUtilityAnswer(contains("Worker 2"))).thenReturn(
                "Q1.\nServlet nhận yêu cầu nào?\nA. HTTP\nB. FTP\nC. DNS\nD. SSH\n"
                        + "Đáp án đúng: A\nGiải thích: HttpServlet xử lý HTTP.");
        when(h.generation().generateWorkerUtilityAnswer(contains(QUIZ_CHECKER)))
                .thenReturn(quizCheck("Ô 1. Chưa điền"));

        CourseRagAnswer result = h.service().generate(servletQuestion(request, SERVLET_BOOK, System.nanoTime(), false));

        assertTrue(result.getAnswer().contains("Chưa điền"));
        assertTrue(result.getAnswer().contains("Bài tập có hướng dẫn"));
        assertTrue(result.getAnswer().contains("Servlet nhận yêu cầu nào?"));
        verify(h.generation()).verifyUnits(org.mockito.ArgumentMatchers.argThat(check ->
                !check.assessCoverage() && check.renderUnits().contains("Servlet nhận yêu cầu nào?")));
        verify(h.generation(), never()).generateWorkerUtilityAnswer(contains("Worker 3"));
        org.mockito.Mockito.verifyNoInteractions(h.cache());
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
