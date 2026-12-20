package com.ragapi.harness.retrieval;
import com.ragapi.service.course.CourseMaterialChunkingService;

import com.ragapi.harness.model.RetrievedCourseChunk;
import com.ragapi.entity.CourseMaterial;
import com.ragapi.service.course.gateway.CourseMaterialStoreGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CourseMaterialTextSearchServiceTest {

    @Mock CourseMaterialStoreGateway materialRepository;
    CourseMaterialTextSearchService service;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        service = new CourseMaterialTextSearchService(materialRepository, new CourseMaterialChunkingService());
    }

    @Test
    void textbookSearchExcludesV1CandidatesAndGoldQa() {
        CourseMaterial textbook = material("book-1", "PDF", "Giáo trình giải thích recursion.");
        CourseMaterial candidate = material("candidate-1", "KNOWLEDGE_CANDIDATE", "Recursion từ V1.");
        candidate.setCategory("senior-approved-knowledge");
        CourseMaterial goldQa = material("gold-1", "GOLD_QA", "Question: recursion Gold answer.");
        when(materialRepository.findByCourseId("PFP191")).thenReturn(List.of(textbook, candidate, goldQa));

        List<RetrievedCourseChunk> result = service.searchTextbook(
                "recursion",
                "PFP191",
                null,
                8
        );

        assertEquals(1, result.size());
        assertEquals("book-1", result.get(0).materialId());
        assertEquals(null, result.get(0).chapterTitle());
        assertEquals(null, result.get(0).sectionTitle());
    }

    @Test
    void approvedKnowledgeSearchMatchesConceptInsideFullAnswerOnly() {
        CourseMaterial textbook = material("book-1", "PDF", "Giáo trình Python cơ bản.");
        CourseMaterial candidate = material(
                "candidate-1",
                "KNOWLEDGE_CANDIDATE",
                "Câu hỏi: PyTorch là gì? Câu trả lời: Forward Propagation đưa dữ liệu qua mạng neural."
        );
        candidate.setCategory("senior-approved-knowledge");
        candidate.setIndexingStatus("INDEXED");
        when(materialRepository.findByCourseId("PFP191")).thenReturn(List.of(textbook, candidate));

        List<RetrievedCourseChunk> result = service.searchApprovedKnowledge(
                "Forward Propagation",
                "PFP191",
                null,
                8
        );

        assertEquals(1, result.size());
        assertEquals("candidate-1", result.get(0).materialId());
    }

    @Test
    void approvedKnowledgeFallbackNeverExposesUnindexedOrFailedMaterials() {
        CourseMaterial indexed = material("indexed", "KNOWLEDGE_CANDIDATE",
                "Câu hỏi: tệp tin là gì? Câu trả lời: Tệp tin lưu dữ liệu.");
        indexed.setIndexingStatus("INDEXED");
        CourseMaterial failed = material("failed", "KNOWLEDGE_CANDIDATE",
                "Câu hỏi: tệp tin là gì? Câu trả lời: Bản chưa được duyệt.");
        failed.setIndexingStatus("FAILED");
        CourseMaterial unindexed = material("unindexed", "KNOWLEDGE_CANDIDATE",
                "Câu hỏi: tệp tin là gì? Câu trả lời: Bản đã gỡ.");
        unindexed.setIndexingStatus("UNINDEXED");
        when(materialRepository.findByCourseId("PFP191"))
                .thenReturn(List.of(failed, unindexed, indexed));

        List<RetrievedCourseChunk> result = service.searchApprovedKnowledge(
                "tệp tin", "PFP191", null, 8);

        assertEquals(List.of("indexed"), result.stream().map(RetrievedCourseChunk::materialId).toList());
    }

    @Test
    void approvedKnowledgeRetrievalKeepsQuestionAndAnswerTogether() {
        String fullAnswer = "Câu hỏi: kiến trúc actor là gì?\nCâu trả lời: "
                + "Phần giải thích nền tảng. ".repeat(150)
                + "Mỗi actor xử lý thông điệp theo trạng thái của nó.";
        CourseMaterial approved = material("approved", "KNOWLEDGE_CANDIDATE", fullAnswer);
        approved.setIndexingStatus("INDEXED");
        when(materialRepository.findByCourseId("PFP191")).thenReturn(List.of(approved));

        List<RetrievedCourseChunk> result = service.searchApprovedKnowledge(
                "actor", "PFP191", null, 8);

        assertEquals(1, result.size());
        assertEquals(fullAnswer, result.get(0).content());
    }

    private CourseMaterial material(String id, String sourceType, String content) {
        CourseMaterial material = new CourseMaterial();
        material.setId(id);
        material.setCourseId("PFP191");
        material.setSourceType(sourceType);
        material.setContent(content);
        material.setMaterialScope("COURSE_SHARED");
        return material;
    }
}
