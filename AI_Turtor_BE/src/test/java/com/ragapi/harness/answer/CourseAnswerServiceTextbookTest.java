package com.ragapi.harness.answer;
import com.ragapi.service.course.CourseMaterialChunkingService;
import com.ragapi.service.llm.OpenRouterChatService;
import com.ragapi.service.pdf.PdfEvidenceLocatorService;
import com.ragapi.harness.curriculum.ChapterOutlineService;
import com.ragapi.harness.learning.LearningPathGroundingService;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.review.TutorCacheHitAuditService;
import com.ragapi.harness.retrieval.CourseSearchContextLimitService;
import com.ragapi.harness.aiworker.AiWorkerTraceService;
import com.ragapi.harness.aiworker.AiWorkerOrchestrator;
import com.ragapi.harness.answer.context.CourseLessonContextService;
import com.ragapi.harness.answer.generation.CourseAnswerGenerationService;
import com.ragapi.harness.answer.generation.CourseAnswerPromptSections;
import com.ragapi.harness.answer.grounding.CourseAnswerEvidenceService;
import com.ragapi.harness.answer.grounding.evidence.CourseAnswerEvidenceSelector;
import com.ragapi.harness.answer.grounding.evidence.CourseAnswerSourceService;
import com.ragapi.harness.answer.orchestration.CourseAnswerPipelineService;
import com.ragapi.harness.answer.orchestration.CourseAnswerGenerationStageService;
import com.ragapi.harness.answer.orchestration.CourseAnswerPreparationService;
import com.ragapi.harness.answer.orchestration.CourseAnswerResultService;
import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.harness.retrieval.ApprovedKnowledgeSearchService;
import com.ragapi.harness.gateway.CourseKnowledgeSearchGateway;
import com.ragapi.infrastructure.llm.OpenRouterCourseAnswerModelAdapter;
import com.ragapi.harness.retrieval.CourseMaterialTextSearchService;
import com.ragapi.harness.retrieval.CourseSectionExpansionService;
import com.ragapi.harness.retrieval.CourseContextRetrievalService;
import com.ragapi.harness.retrieval.CourseRetrievalCandidateService;
import com.ragapi.harness.retrieval.CourseRetrievalMergeService;
import com.ragapi.harness.retrieval.CourseRetrievalQueryService;
import com.ragapi.harness.retrieval.LocalRetrievalQueryProcessor;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagQueryIntent;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import com.ragapi.repository.CourseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseAnswerServiceTextbookTest {

    @Mock CourseKnowledgeSearchGateway vectorService;
    @Mock CourseMaterialTextSearchService fallbackSearchService;
    @Mock OpenRouterChatService chatService;
    @Mock CourseMaterialStoreGateway materialRepository;
    @Mock CourseRepository courseRepository;
    @Mock CanonicalTutorAnswerCacheService answerCacheService;
    @Mock TutorCacheHitAuditService cacheHitAuditService;
    @Mock CourseSearchContextLimitService contextBudgetService;
    @Mock ApprovedKnowledgeSearchService approvedKnowledgeRetrievalService;
    @Mock ChapterOutlineService chapterOutlineService;
    @Mock PdfEvidenceLocatorService pdfEvidenceLocatorService;
    private final CourseSectionExpansionService parentChildRetrievalService =
            new CourseSectionExpansionService(new CourseMaterialChunkingService());

    private CourseAnswerService service;

    @BeforeEach
    void setUp() {
        CourseRetrievalCandidateService candidateService = new CourseRetrievalCandidateService(
                vectorService, fallbackSearchService);
        CourseRetrievalMergeService mergeService = new CourseRetrievalMergeService(
                materialRepository,
                contextBudgetService,
                approvedKnowledgeRetrievalService,
                parentChildRetrievalService,
                candidateService,
                new com.ragapi.harness.curriculum.CourseChapterExcerptCache(
                        org.mockito.Mockito.mock(com.ragapi.harness.repository.CourseChapterOutlineRepository.class))
        );
        CourseContextRetrievalService contextRetrievalService = new CourseContextRetrievalService(
                new CourseRetrievalQueryService(new LocalRetrievalQueryProcessor()),
                candidateService,
                mergeService
        );
        CourseAnswerGenerationService generationService = new CourseAnswerGenerationService(
                new OpenRouterCourseAnswerModelAdapter(chatService));
        CourseMaterialChunkingService chunkingService = new CourseMaterialChunkingService();
        CourseAnswerEvidenceSelector evidenceSelector = new CourseAnswerEvidenceSelector();
        CourseAnswerSourceService sourceService = new CourseAnswerSourceService(
                courseRepository,
                pdfEvidenceLocatorService,
                evidenceSelector
        );
        CourseAnswerRequestPolicyService requestPolicyService = new CourseAnswerRequestPolicyService();
        CourseLessonContextService lessonContextService = new CourseLessonContextService(
                materialRepository,
                chapterOutlineService,
                chunkingService,
                contextBudgetService
        );
        AiWorkerTraceService workerTraceService = org.mockito.Mockito.mock(AiWorkerTraceService.class);
        CourseAnswerEvidenceService evidenceService = new CourseAnswerEvidenceService(sourceService, evidenceSelector);
        CourseAnswerResultService resultService = new CourseAnswerResultService();
        CourseAnswerPipelineService pipelineService = new CourseAnswerPipelineService(
                new CourseAnswerPreparationService(
                        contextRetrievalService,
                        requestPolicyService,
                        lessonContextService,
                        evidenceService,
                        org.mockito.Mockito.mock(com.ragapi.harness.aiworker.PromptGuardService.class)
                ),
                resultService,
                answerCacheService,
                cacheHitAuditService,
                new CourseAnswerGenerationStageService(
                        generationService,
                        new CourseAnswerPromptSections(),
                        evidenceService,
                        answerCacheService,
                        resultService,
                        workerTraceService,
                        new AiWorkerOrchestrator(Runnable::run, workerTraceService)
                ),
                evidenceService,
                workerTraceService
        );
        service = new CourseAnswerService(generationService, pipelineService, requestPolicyService);
        // Worker 1 now enters through generateWorker1Answer; delegate it to the
        // per-question generate(...) stubs each test already declares.
        org.mockito.Mockito.lenient().when(chatService.generateWorker1Answer(anyString(), anyString()))
                .thenAnswer(invocation -> chatService.generate(
                        invocation.getArgument(0), invocation.getArgument(1)));
        // These tests cover retrieval and sources; the grounding check (fail-closed) passes here.
        org.mockito.Mockito.lenient().when(chatService.generateGroundedUtility(org.mockito.ArgumentMatchers.contains("<tutor_content>")))
                .thenAnswer(invocation -> com.ragapi.harness.answer.grounding.verification.VerdictStubs
                        .allSupportedJson(invocation.getArgument(0)));
        org.mockito.Mockito.lenient().when(materialRepository.findMetadataByIds(any()))
                .thenAnswer(invocation -> {
                    List<CourseMaterial> loaded = materialRepository.findAllById(invocation.getArgument(0));
                    return loaded == null ? List.of() : loaded;
                });
        org.mockito.Mockito.lenient().when(materialRepository.findMetadataById(anyString()))
                .thenAnswer(invocation -> materialRepository.findById(invocation.getArgument(0)));
    }

    @Test
    void textbookExamSkipsCacheAndLearnedKnowledge() throws Exception {
        RetrievedCourseChunk textbookChunk = new RetrievedCourseChunk(
                "PRO la he dieu hanh thoi gian thuc dung trong giao trinh.",
                0.95,
                "material-1",
                "PRJ301",
                null,
                "teacher-1",
                "COURSE_SHARED"
        );
        when(vectorService.searchTextbookWithScores(anyString(), eq("PRJ301"), isNull()))
                .thenReturn(List.of(textbookChunk));
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(materialRepository.findAllById(any())).thenReturn(List.of());
        when(courseRepository.findByCourseId("PRJ301")).thenReturn(Optional.empty());
        when(chatService.generate(anyString(), eq("PRO la gi?")))
                .thenReturn("Theo giao trinh, PRO la he dieu hanh thoi gian thuc.");

        CourseRagAnswer answer = service.askWithConfidenceFromTextbook("PRO la gi?", "PRJ301", null);

        assertTrue(answer.getAnswer().startsWith("Theo giao trinh, PRO la he dieu hanh thoi gian thuc.\n"));
        assertTrue(answer.getAnswer().contains("## Nguồn tài liệu đã dùng"));
        assertFalse(answer.getEscalationRecommended());
        verify(vectorService).searchTextbookWithScores(anyString(), eq("PRJ301"), isNull());
        verify(vectorService, never()).searchWithScores(anyString(), anyString(), any());
        verifyNoInteractions(answerCacheService, cacheHitAuditService, approvedKnowledgeRetrievalService);
        verify(fallbackSearchService, never()).search(anyString(), anyString(), any(), any(Integer.class));
    }

    @Test
    void generatedInsufficientMaterialAnswerDoesNotKeepRetrievalConfidenceOrEvidence() throws Exception {
        RetrievedCourseChunk textbookChunk = new RetrievedCourseChunk(
                "So sánh hai phương pháp dùng dictionary: get và if/in.",
                0.95,
                "material-1",
                "PFP191",
                null,
                "teacher-1",
                "COURSE_SHARED"
        );
        when(vectorService.searchTextbookWithScores(anyString(), eq("PFP191"), isNull()))
                .thenReturn(List.of(textbookChunk));
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(materialRepository.findAllById(any())).thenReturn(List.of());
        when(chatService.generate(anyString(), eq("So sánh hai phương pháp")))
                .thenReturn("[[NOT_IN_MATERIAL]]");

        CourseRagAnswer answer = service.askWithConfidenceFromTextbook(
                "So sánh hai phương pháp", "PFP191", null);

        assertEquals(0.0, answer.getConfidence());
        assertEquals("NONE", answer.getGroundingType());
        assertTrue(answer.getSources().isEmpty());
        assertTrue(answer.getSourceEvidence().isEmpty());
        assertTrue(answer.getEscalationRecommended());
        assertTrue(answer.getAnswer().contains("chưa đủ nội dung"));
    }

    @Test
    void studentAskRetrievesTextbooksFirstAndNeverUsesUnfilteredSearch() throws Exception {
        RetrievedCourseChunk textbookChunk = new RetrievedCourseChunk(
                "Java EE builds on Java SE and adds enterprise APIs.",
                0.91,
                "pdf-1",
                "PRJ301",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        when(vectorService.searchTextbookWithScores(anyString(), eq("PRJ301"), isNull()))
                .thenReturn(List.of(textbookChunk));
        when(vectorService.searchGoldQaTeachingNotesWithScores(anyString(), eq("PRJ301"), isNull(), eq(2)))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant(anyString(), eq("PRJ301"), isNull()))
                .thenReturn(List.of());
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(materialRepository.findAllById(any())).thenReturn(List.of());
        when(answerCacheService.lookupExactRagAnswer(eq("PRJ301"), isNull(), anyString(), isNull())).thenReturn(Optional.empty());
        when(answerCacheService.lookupEarlySemanticRagAnswer(eq("PRJ301"), isNull(), anyString(), isNull())).thenReturn(Optional.empty());
        when(answerCacheService.lookupSemanticRagAnswer(eq("PRJ301"), isNull(), anyString(), any(Double.class), any(), isNull()))
                .thenReturn(Optional.empty());
        when(chatService.generate(anyString(), eq("Java EE vs Java SE")))
                .thenReturn("Theo giao trinh, Java EE xay tren Java SE.");

        CourseRagAnswer answer = service.askWithConfidence("Java EE vs Java SE", "PRJ301", null);

        assertTrue(answer.getAnswer().startsWith("Theo giao trinh, Java EE xay tren Java SE.\n"));
        assertFalse(answer.getAnswer().contains("Bài tập có hướng dẫn"));
        verify(vectorService).searchTextbookWithScores(anyString(), eq("PRJ301"), isNull());
        verify(vectorService).searchGoldQaTeachingNotesWithScores(anyString(), eq("PRJ301"), isNull(), eq(2));
        verify(vectorService, never()).searchWithScores(anyString(), anyString(), any());
    }

    /**
     * A cache hit is the answer as it was checked, with the citations stored with it: it is not
     * rewritten, and today's retrieval does not add citations it was never checked against.
     */
    @Test
    void aCacheHitIsDeliveredAsCheckedWithItsStoredCitations() throws Exception {
        RetrievedCourseChunk todaysChunk = new RetrievedCourseChunk(
                "Java EE builds on Java SE and adds enterprise APIs.",
                0.91, "pdf-today", "PRJ301", null, "teacher-1", "COURSE_SHARED", "PDF");
        when(vectorService.searchTextbookWithScores(anyString(), eq("PRJ301"), isNull()))
                .thenReturn(List.of(todaysChunk));
        when(vectorService.searchGoldQaTeachingNotesWithScores(anyString(), eq("PRJ301"), isNull(), eq(2)))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant(anyString(), eq("PRJ301"), isNull()))
                .thenReturn(List.of());
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(materialRepository.findAllById(any())).thenReturn(List.of());
        com.ragapi.dto.RagSourceEvidence stored = com.ragapi.dto.RagSourceEvidence.builder()
                .courseId("PRJ301").materialId("pdf-checked").excerpt("Java EE xây trên Java SE.").build();
        String checkedText = "Theo giáo trình, Java EE xây trên Java SE.";
        when(answerCacheService.lookupExactRagAnswer(eq("PRJ301"), isNull(), anyString(), isNull()))
                .thenReturn(Optional.of(CourseRagAnswer.builder()
                        .answer(checkedText)
                        .confidence(0.9)
                        .sources(List.of("pdf-checked"))
                        .sourceEvidence(List.of(stored))
                        .groundingType("COURSE_MATERIAL")
                        .answerStatus(com.ragapi.dto.AnswerStatus.PARTIAL)
                        .build()));
        when(cacheHitAuditService.completeHit(any(), anyLong())).thenAnswer(invocation -> invocation.getArgument(0));

        CourseRagAnswer answer = service.askWithConfidence("Java EE vs Java SE", "PRJ301", null);

        assertEquals(checkedText, answer.getAnswer());
        assertEquals(List.of("pdf-checked"), answer.getSources());
        assertEquals(List.of(stored), answer.getSourceEvidence());
        assertEquals(com.ragapi.dto.AnswerStatus.PARTIAL, answer.getAnswerStatus());
        verify(chatService, never()).generate(anyString(), anyString());
        verify(chatService, never()).generateWorker1Answer(anyString(), anyString());
        verify(answerCacheService, never()).storeVerifiedRagAnswer(any(), any(), any(), any(), any());
        verify(answerCacheService, never()).storeVerifiedRagAnswerAsync(any(), any(), any(), any(), any());
    }

    @Test
    void studentAskUsesSeniorApprovedPyTorchKnowledgeAndPreservesProvenance() throws Exception {
        String question = "PyTorch là gì?";
        String primaryContent = "Python lists support append, pop, insert, and slicing operations.";
        String approvedContent = """
                Câu hỏi: pytorch là gì ? nó được dùng để làm gì ?
                Câu trả lời: PyTorch là một thư viện học máy mã nguồn mở cho Python. Nó được dùng để xây dựng, huấn luyện và suy luận các mô hình mạng nơ-ron bằng tensor và cơ chế tự động tính gradient.
                """;
        RetrievedCourseChunk primaryChunk = new RetrievedCourseChunk(
                primaryContent,
                0.93,
                "pfp191-main",
                "PFP191",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        RetrievedCourseChunk approvedChunk = new RetrievedCourseChunk(
                approvedContent,
                0.96,
                "approved-material-pytorch",
                "PFP191",
                null,
                "senior-1",
                "COURSE_SHARED",
                "KNOWLEDGE_CANDIDATE"
        );
        CourseMaterial primaryMaterial = new CourseMaterial();
        primaryMaterial.setId("pfp191-main");
        primaryMaterial.setTitle("Main PFP191 Material");
        primaryMaterial.setCourseId("PFP191");
        primaryMaterial.setSourceType("PDF");
        primaryMaterial.setContent(primaryContent);
        CourseMaterial approvedMaterial = new CourseMaterial();
        approvedMaterial.setId("approved-material-pytorch");
        approvedMaterial.setTitle("Senior-approved PyTorch answer");
        approvedMaterial.setCourseId("PFP191");
        approvedMaterial.setSourceType("KNOWLEDGE_CANDIDATE");
        approvedMaterial.setCategory("senior-approved-knowledge");
        approvedMaterial.setKnowledgeCandidateId("candidate-pytorch");
        approvedMaterial.setApprovedByName("Senior Mentor");
        approvedMaterial.setContent(approvedContent);

        when(vectorService.searchTextbookWithScores(anyString(), eq("PFP191"), isNull()))
                .thenReturn(List.of(primaryChunk));
        when(vectorService.searchGoldQaTeachingNotesWithScores(anyString(), eq("PFP191"), isNull(), eq(2)))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant(
                eq(question), eq("PFP191"), isNull(), isNull()))
                .thenReturn(List.of(approvedChunk));
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(materialRepository.findAllById(any()))
                .thenReturn(List.of(primaryMaterial, approvedMaterial));
        when(courseRepository.findByCourseId("PFP191")).thenReturn(Optional.empty());
        when(chatService.generate(anyString(), eq(question)))
                .thenReturn("PyTorch là thư viện học máy mã nguồn mở dùng để xây dựng và huấn luyện mạng nơ-ron.");

        CourseRagAnswer answer = service.askWithConfidence(question, "PFP191", null);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(promptCaptor.capture(), eq(question));
        assertTrue(promptCaptor.getValue().contains(approvedContent));
        assertEquals("COURSE_MATERIAL_WITH_APPROVED_KNOWLEDGE", answer.getGroundingType());
        assertTrue(answer.getSources().contains("approvedKnowledgeId=candidate-pytorch"));
        assertTrue(answer.getSourceEvidence().stream().anyMatch(evidence ->
                "SENIOR_APPROVED_KNOWLEDGE".equals(evidence.getSourceKind())
                        && "candidate-pytorch".equals(evidence.getKnowledgeCandidateId())));
    }

    @Test
    void studentAskKeepsMultipleDistinctChunksFromTheSamePdf() throws Exception {
        RetrievedCourseChunk definitionChunk = new RetrievedCourseChunk(
                "A cache hit occurs when requested data is found in cache memory.",
                0.94,
                "cea-textbook",
                "CEA201",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        RetrievedCourseChunk missChunk = new RetrievedCourseChunk(
                "A cache miss requires fetching the requested block from main memory.",
                0.92,
                "cea-textbook",
                "CEA201",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        when(vectorService.searchTextbookWithScores(anyString(), eq("CEA201"), isNull()))
                .thenReturn(List.of(definitionChunk, missChunk));
        when(vectorService.searchGoldQaTeachingNotesWithScores(anyString(), eq("CEA201"), isNull(), eq(2)))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant(anyString(), eq("CEA201"), isNull()))
                .thenReturn(List.of());
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(materialRepository.findAllById(any())).thenReturn(List.of());
        when(courseRepository.findByCourseId("CEA201")).thenReturn(Optional.empty());
        when(answerCacheService.lookupExactRagAnswer(eq("CEA201"), isNull(), anyString(), isNull())).thenReturn(Optional.empty());
        when(answerCacheService.lookupEarlySemanticRagAnswer(eq("CEA201"), isNull(), anyString(), isNull())).thenReturn(Optional.empty());
        when(answerCacheService.lookupSemanticRagAnswer(eq("CEA201"), isNull(), anyString(), any(Double.class), any(), isNull()))
                .thenReturn(Optional.empty());
        when(chatService.generate(anyString(), eq("Cache hit và cache miss là gì?")))
                .thenReturn("Cache hit tìm thấy dữ liệu trong cache; cache miss phải đọc từ bộ nhớ chính.");

        service.askWithConfidence("Cache hit và cache miss là gì?", "CEA201", null);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(promptCaptor.capture(), eq("Cache hit và cache miss là gì?"));
        assertTrue(promptCaptor.getValue().contains(definitionChunk.content()));
        assertTrue(promptCaptor.getValue().contains(missChunk.content()));
    }

    @Test
    void hybridRetrievalKeepsExactLexicalEvidenceWhenVectorCandidateIsOffTopic() throws Exception {
        String question = "What is write-through allocation?";
        RetrievedCourseChunk vectorChunk = new RetrievedCourseChunk(
                "Parallel applications use cluster middleware.",
                0.91,
                "textbook",
                "CEA201",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        RetrievedCourseChunk lexicalChunk = new RetrievedCourseChunk(
                "Write-through is a cache policy that updates main memory on every cache write.",
                0.82,
                "textbook",
                "CEA201",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        when(vectorService.searchTextbookWithScores(question, "CEA201", null))
                .thenReturn(List.of(vectorChunk));
        when(fallbackSearchService.searchTextbook(question, "CEA201", null, 8))
                .thenReturn(List.of(lexicalChunk));
        when(vectorService.searchGoldQaTeachingNotesWithScores(question, "CEA201", null, 2))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant(question, "CEA201", null))
                .thenReturn(List.of());
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CourseMaterial material = new CourseMaterial();
        material.setId("textbook");
        material.setTitle("Computer Architecture");
        material.setCourseId("CEA201");
        material.setSourceType("PDF");
        material.setContent(vectorChunk.content() + "\n\n" + lexicalChunk.content());
        when(materialRepository.findAllById(any())).thenReturn(List.of(material));
        when(courseRepository.findByCourseId("CEA201")).thenReturn(Optional.empty());
        when(answerCacheService.lookupExactRagAnswer("CEA201", null, question, null)).thenReturn(Optional.empty());
        when(answerCacheService.lookupEarlySemanticRagAnswer("CEA201", null, question, null)).thenReturn(Optional.empty());
        when(answerCacheService.lookupSemanticRagAnswer(eq("CEA201"), isNull(), eq(question), any(Double.class), any(), isNull()))
                .thenReturn(Optional.empty());
        when(chatService.generate(anyString(), eq(question)))
                .thenReturn("Write-through updates cache and main memory on each write.");
        when(pdfEvidenceLocatorService.locate(eq(material), contains("Write-through")))
                .thenReturn(new PdfEvidenceLocatorService.PageLocation(42, 42));

        CourseRagAnswer answer = service.askWithConfidence(question, "CEA201", null);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(promptCaptor.capture(), eq(question));
        assertTrue(promptCaptor.getValue().contains(lexicalChunk.content()));
        assertEquals(1, answer.getSourceEvidence().size());
        assertTrue(answer.getSourceEvidence().get(0).getExcerpt().contains("Write-through"));
        assertFalse(answer.getSourceEvidence().get(0).getExcerpt().contains("cluster middleware"));
        assertEquals(42, answer.getSourceEvidence().get(0).getPageStart());
        assertFalse(answer.getSourceEvidence().get(0).getPageEstimated());
    }

    @Test
    void exampleFollowUpRetrievesPreviousQuestionNotBareExampleQuery() throws Exception {
        String followUp = "có ví dụ ko?";
        String previous = "Servlet Specification giúp mình hiểu khái niệm của phần này với?";
        String retrievalFocus = previous + " " + followUp;
        RetrievedCourseChunk specChunk = new RetrievedCourseChunk(
                "The Servlet Specification defines servlet lifecycle methods init, service, destroy.",
                0.71,
                "spec",
                "PRJ301",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        RetrievedCourseChunk jspxChunk = new RetrievedCourseChunk(
                "JSP Document (JSPX) is an XML JSP file. Example: <jsp:directive.page />",
                0.93,
                "jspx",
                "PRJ301",
                null,
                "teacher-1",
                "COURSE_SHARED",
                "PDF"
        );
        when(vectorService.searchTextbookWithScores(eq(retrievalFocus), eq("PRJ301"), isNull()))
                .thenReturn(List.of(jspxChunk, specChunk));
        when(fallbackSearchService.searchTextbook(eq(retrievalFocus), eq("PRJ301"), isNull(), eq(8)))
                .thenReturn(List.of(specChunk));
        when(vectorService.searchGoldQaTeachingNotesWithScores(eq(retrievalFocus), eq("PRJ301"), isNull(), eq(2)))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant(eq(retrievalFocus), eq("PRJ301"), isNull()))
                .thenReturn(List.of());
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(chatService.generate(anyString(), eq(followUp)))
                .thenReturn("Servlet Specification quy định init, service, destroy.");

        CourseRagAnswer answer = service.askWithConfidence(followUp, "PRJ301", null, "EXPLAIN_CONCEPT", previous);

        assertTrue(answer.getAnswer().startsWith("Servlet Specification quy định init, service, destroy.\n"));
        assertFalse(answer.getAnswer().contains("Bài tập có hướng dẫn"));
        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(promptCaptor.capture(), eq(followUp));
        assertTrue(promptCaptor.getValue().contains(specChunk.content()));
        verify(vectorService).searchTextbookWithScores(eq(retrievalFocus), eq("PRJ301"), isNull());
        verify(fallbackSearchService, never()).searchTextbook(any(), any(), any(), anyInt());
        verifyNoInteractions(answerCacheService, cacheHitAuditService);
    }

    @Test
    void sourceBackedStudyTipPinsTheOriginalBrontosaurusChunk() throws Exception {
        String question = "Ôn tập phần \"Đọc lại ví dụ brontosaurus để thấy lợi ích của get\"";
        CourseMaterial material = new CourseMaterial();
        material.setId("pythonlearn");
        material.setTitle("Main Material VN");
        material.setCourseId("PFP191");
        material.setMaterialScope("COURSE_SHARED");
        material.setSourceType("PDF");
        material.setContent("""
                CHAPTER 1 INTRODUCTION
                This opening chapter explains how programs are executed and contains unrelated material.

                CHAPTER 9 DICTIONARIES
                Dictionaries have a method called get that takes a key and a default value.
                We can use get to write the histogram loop more concisely.
                word = 'brontosaurus'
                d = dict()
                for c in word:
                    d[c] = d.get(c, 0) + 1
                print(d)
                The get method handles a missing key by returning the supplied default value.
                """);
        CourseMaterialChunkingService chunker = new CourseMaterialChunkingService();
        String sourceChunkId = chunker.chunkHierarchically(material).stream()
                .filter(chunk -> chunk.content().contains("brontosaurus"))
                .findFirst()
                .orElseThrow()
                .chunkId();
        RagQueryIntent sourceIntent = RagQueryIntent.builder()
                .learningObjective("brontosaurus get")
                .retrievalQuery("brontosaurus get")
                .retrievalTerms(List.of("brontosaurus", "get"))
                .teachingMode("EXPLAIN_CONCEPT")
                .sourceMaterialIds(List.of("pythonlearn"))
                .sourceChunkIds(List.of(sourceChunkId))
                .sourceTerms(List.of("brontosaurus", "get"))
                .build();

        when(vectorService.searchTextbookWithScores("brontosaurus get", "PFP191", null))
                .thenReturn(List.of());
        when(vectorService.searchTextbookKeywordWithScores("brontosaurus get", "PFP191", null, 12))
                .thenReturn(List.of());
        when(fallbackSearchService.searchTextbook("brontosaurus get", "PFP191", null, 8))
                .thenReturn(List.of());
        when(vectorService.searchGoldQaTeachingNotesWithScores("brontosaurus get", "PFP191", null, 2))
                .thenReturn(List.of());
        when(approvedKnowledgeRetrievalService.retrieveRelevant("brontosaurus get", "PFP191", null))
                .thenReturn(List.of());
        when(materialRepository.findAllById(any())).thenReturn(List.of(material));
        when(contextBudgetService.applyBudget(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(courseRepository.findByCourseId("PFP191")).thenReturn(Optional.empty());
        when(chatService.generate(anyString(), eq(question)))
                .thenReturn("get(key, 0) trả về 0 khi ký tự chưa có trong từ điển.");

        CourseRagAnswer answer = service.askWithImprovePlanContext(
                question, "PFP191", null, "", "", sourceIntent);

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatService).generate(promptCaptor.capture(), eq(question));
        assertTrue(promptCaptor.getValue().contains("word = 'brontosaurus'"));
        assertTrue(promptCaptor.getValue().contains("d.get(c, 0) + 1"));
        assertTrue(answer.getSourceEvidence().stream()
                .anyMatch(evidence -> sourceChunkId.equals(evidence.getChunkId())));
        verifyNoInteractions(answerCacheService, cacheHitAuditService);
    }
}
