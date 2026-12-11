package com.ragapi.service;
import com.ragapi.service.cache.SharedRedisCacheService;
import com.ragapi.service.llm.EmbeddingService;
import com.ragapi.service.pdf.PdfPageRenderService;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;

import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.harness.entity.CanonicalTutorAnswer;
import com.ragapi.harness.util.GroundingPromptRules;
import com.ragapi.harness.repository.CanonicalTutorAnswerRepository;
import com.ragapi.util.EmbeddingSimilarityUtil;
import dev.langchain4j.data.embedding.Embedding;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticTutorAnswerCacheServiceTest {

    @Mock
    private CanonicalTutorAnswerRepository repository;

    @Mock
    private EmbeddingService embeddingService;

    @Mock
    private PdfPageRenderService pdfPageRenderService;

    @Mock
    private MongoTemplate mongoTemplate;

    @Mock
    private SharedRedisCacheService sharedRedisCache;

    @InjectMocks
    private CanonicalTutorAnswerCacheService cacheService;

    private List<Float> servletEmbedding;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(cacheService, "enabled", true);
        ReflectionTestUtils.setField(cacheService, "semanticEnabled", true);
        ReflectionTestUtils.setField(cacheService, "semanticMinSimilarity", 0.90);
        ReflectionTestUtils.setField(cacheService, "semanticMinKeywordOverlap", 0.45);
        ReflectionTestUtils.setField(cacheService, "semanticMinSourceOverlap", 0.20);
        ReflectionTestUtils.setField(cacheService, "semanticEarlyMinSimilarity", 0.96);
        ReflectionTestUtils.setField(cacheService, "semanticEarlyMinKeywordOverlap", 0.65);
        ReflectionTestUtils.setField(cacheService, "semanticEarlyMinEvidenceCount", 1);
        ReflectionTestUtils.setField(cacheService, "semanticMaxCandidates", 100);
        servletEmbedding = List.of(1.0f, 0.0f, 0.0f);
    }

    @Test
    void lookupRagAnswer_usesSemanticHitWhenAcademicGatesPass() {
        CanonicalTutorAnswer cached = CanonicalTutorAnswer.builder()
                .groundingPolicy(GroundingPromptRules.POLICY_FINGERPRINT)
                .createdAt(java.time.LocalDateTime.now())
                .id("cached-id")
                .courseId("CEA201")
                .classId("")
                .mode("RAG")
                .question("Servlet là gì?")
                .answer("Servlet là thành phần xử lý request trên server.")
                .confidence(0.82)
                .sources(List.of("mat-servlet-1"))
                .groundingType("COURSE_MATERIAL")
                .questionEmbedding(servletEmbedding)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();

        when(repository.findById(anyString())).thenReturn(Optional.empty());
        when(repository.findByCourseIdAndClassIdAndModeAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("CEA201"), eq(""), eq("RAG"), any(LocalDateTime.class))).thenReturn(List.of(cached));
        when(embeddingService.generateQueryEmbedding("Giải thích servlet là gì?"))
                .thenReturn(new Embedding(new float[]{0.99f, 0.01f, 0.0f}));

        Optional<CourseRagAnswer> hit = cacheService.lookupRagAnswer(
                "CEA201",
                null,
                "Giải thích servlet là gì?",
                0.75,
                List.of("mat-servlet-1", "mat-servlet-2")
        );

        assertThat(hit).isPresent();
        assertThat(hit.get().getAnswer()).contains("Servlet");
        assertThat(hit.get().getCacheHitMetadata().getHitType()).isEqualTo("SEMANTIC_VERIFIED");
    }

    @Test
    void lookupEarlySemanticRagAnswer_requiresStrictSimilarityKeywordsAndEvidence() {
        CanonicalTutorAnswer cached = CanonicalTutorAnswer.builder()
                .groundingPolicy(GroundingPromptRules.POLICY_FINGERPRINT)
                .createdAt(java.time.LocalDateTime.now())
                .id("early-cache-id")
                .courseId("CEA201")
                .classId("CEA201-01")
                .mode("RAG")
                .question("Servlet xử lý HTTP request như thế nào?")
                .answer("Servlet nhận và xử lý HTTP request trong web container.")
                .confidence(0.85)
                .sources(List.of("materialId=mat-servlet-1"))
                .sourceEvidence(List.of(RagSourceEvidence.builder()
                        .courseId("CEA201")
                        .materialId("mat-servlet-1")
                        .build()))
                .groundingType("COURSE_MATERIAL")
                .questionEmbedding(servletEmbedding)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();
        when(repository.findByCourseIdAndClassIdAndModeAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("CEA201"), eq("CEA201-01"), eq("RAG"), any(LocalDateTime.class)))
                .thenReturn(List.of(cached));
        when(embeddingService.generateQueryEmbedding("Servlet xử lý HTTP request như thế nào?"))
                .thenReturn(new Embedding(new float[]{1.0f, 0.0f, 0.0f}));

        Optional<CourseRagAnswer> hit = cacheService.lookupEarlySemanticRagAnswer(
                "CEA201", "CEA201-01", "Servlet xử lý HTTP request như thế nào?");

        assertThat(hit).isPresent();
        assertThat(hit.get().getCacheHitMetadata().getHitType()).isEqualTo("SEMANTIC_EARLY");
        assertThat(hit.get().getCacheHitMetadata().getMatchedCacheId()).isEqualTo("early-cache-id");
    }

    @Test
    void lookupRagAnswer_rejectsSemanticHitWhenSourcesDoNotOverlap() {
        CanonicalTutorAnswer cached = CanonicalTutorAnswer.builder()
                .groundingPolicy(GroundingPromptRules.POLICY_FINGERPRINT)
                .createdAt(java.time.LocalDateTime.now())
                .id("cached-id")
                .courseId("CEA201")
                .classId("")
                .mode("RAG")
                .question("Servlet là gì?")
                .answer("Servlet là thành phần xử lý request trên server.")
                .confidence(0.82)
                .sources(List.of("mat-servlet-1"))
                .groundingType("COURSE_MATERIAL")
                .questionEmbedding(servletEmbedding)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();

        when(repository.findById(anyString())).thenReturn(Optional.empty());
        when(repository.findByCourseIdAndClassIdAndModeAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("CEA201"), eq(""), eq("RAG"), any(LocalDateTime.class))).thenReturn(List.of(cached));
        when(embeddingService.generateQueryEmbedding("Giải thích servlet là gì?"))
                .thenReturn(new Embedding(new float[]{0.99f, 0.01f, 0.0f}));

        Optional<CourseRagAnswer> hit = cacheService.lookupRagAnswer(
                "CEA201",
                null,
                "Giải thích servlet là gì?",
                0.75,
                List.of("mat-jsp-1")
        );

        assertThat(hit).isEmpty();
    }

    @Test
    void storeRagAnswer_skipsLowConfidenceAnswers() {
        CourseRagAnswer answer = CourseRagAnswer.builder()
                .answer("Câu trả lời")
                .confidence(0.4)
                .sources(List.of("mat-1"))
                .groundingType("COURSE_MATERIAL")
                .build();

        cacheService.storeVerifiedRagAnswer("CEA201", null, "Servlet là gì?", answer);

        verify(mongoTemplate, never()).upsert(any(), any(), eq(CanonicalTutorAnswer.class));
    }

    @Test
    void storeRagAnswer_skipsAnswersThatRequireEscalation() {
        CourseRagAnswer answer = CourseRagAnswer.builder()
                .answer("Tài liệu chưa đủ để trả lời chắc chắn.")
                .confidence(0.9)
                .sources(List.of("mat-1"))
                .groundingType("COURSE_MATERIAL")
                .escalationRecommended(true)
                .escalationReason("Insufficient material")
                .build();

        cacheService.storeVerifiedRagAnswer("CEA201", null, "Servlet là gì?", answer);

        verify(mongoTemplate, never()).upsert(any(), any(), eq(CanonicalTutorAnswer.class));
        verify(embeddingService, never()).generateQueryEmbedding(anyString());
    }

    @Test
    void anEntryWithoutTheCurrentGroundingPolicyIsNotReused() {
        for (String policy : new String[]{null, "g2-000000000000"}) {
            CanonicalTutorAnswer cached = CanonicalTutorAnswer.builder()
                    .groundingPolicy(policy)
                    .createdAt(LocalDateTime.now())
                    .id("unchecked-id")
                    .courseId("CEA201")
                    .classId("")
                    .mode("RAG")
                    .question("Servlet là gì?")
                    .answer("Servlet là thành phần xử lý request trên server.")
                    .confidence(0.82)
                    .sources(List.of("mat-servlet-1"))
                    .groundingType("COURSE_MATERIAL")
                    .questionEmbedding(servletEmbedding)
                    .expiresAt(LocalDateTime.now().plusHours(24))
                    .build();
            when(repository.findById(anyString())).thenReturn(Optional.of(cached));
            when(repository.findByCourseIdAndClassIdAndModeAndExpiresAtAfterOrderByCreatedAtDesc(
                    eq("CEA201"), eq(""), eq("RAG"), any(LocalDateTime.class))).thenReturn(List.of(cached));
            when(embeddingService.generateQueryEmbedding("Giải thích servlet là gì?"))
                    .thenReturn(new Embedding(new float[]{0.99f, 0.01f, 0.0f}));

            assertThat(cacheService.lookupExactRagAnswer("CEA201", null, "Servlet là gì?")).isEmpty();
            assertThat(cacheService.lookupRagAnswer("CEA201", null, "Giải thích servlet là gì?", 0.75,
                    List.of("mat-servlet-1"))).isEmpty();
        }
    }

    @Test
    void aSeniorReviewedEntryIsReusedWithoutAPolicy() {
        CanonicalTutorAnswer reviewed = CanonicalTutorAnswer.builder()
                .reviewStatus("SENIOR_APPROVED")
                .mode("RAG")
                .build();
        CanonicalTutorAnswer unchecked = CanonicalTutorAnswer.builder().mode("RAG").build();

        assertThat(cacheService.checkedForGrounding(reviewed)).isTrue();
        assertThat(cacheService.checkedForGrounding(unchecked)).isFalse();
    }

    @Test
    void aVerifiedAnswerIsStoredWithTheCurrentGroundingPolicy() {
        CourseRagAnswer answer = CourseRagAnswer.builder()
                .answer("Servlet là thành phần xử lý request trên server.")
                .confidence(0.9)
                .sources(List.of("mat-1"))
                .groundingType("COURSE_MATERIAL")
                .build();
        when(embeddingService.generateQueryEmbedding(anyString()))
                .thenReturn(new Embedding(new float[]{1.0f, 0.0f, 0.0f}));

        cacheService.storeVerifiedRagAnswer("CEA201", null, "Servlet là gì?", answer);

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).upsert(any(Query.class), update.capture(), eq(CanonicalTutorAnswer.class));
        assertThat(update.getValue().getUpdateObject().get("$set", org.bson.Document.class).get("groundingPolicy"))
                .isEqualTo(GroundingPromptRules.POLICY_FINGERPRINT);
    }

    @Test
    void embeddingSimilarityTreatsNearIdenticalVectorsAsHighScore() {
        double score = EmbeddingSimilarityUtil.cosineSimilarity(
                List.of(1.0f, 0.0f),
                List.of(0.99f, 0.01f)
        );
        assertThat(score).isGreaterThan(0.99);
    }
}
