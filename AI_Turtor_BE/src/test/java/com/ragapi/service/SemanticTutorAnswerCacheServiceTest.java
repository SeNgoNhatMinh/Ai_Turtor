package com.ragapi.service;
import com.ragapi.service.cache.SharedRedisCacheService;
import com.ragapi.service.llm.EmbeddingService;
import com.ragapi.service.pdf.PdfPageRenderService;
import com.ragapi.harness.review.CachedRagAnswer;
import com.ragapi.harness.review.CanonicalTutorAnswerCacheService;
import com.ragapi.harness.review.CourseMaterialChangedEvent;
import com.ragapi.harness.review.MaterialVersionService;
import com.ragapi.harness.entity.CachedAnswerProvenance;
import com.ragapi.dto.AnswerProvenance;
import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.UpdateResult;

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

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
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

    @Mock
    private MaterialVersionService materialVersions;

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
                .provenance(checkedAgainstMaterial("Servlet là thành phần xử lý request trên server."))
                .confidence(0.82)
                .sources(List.of("mat-servlet-1"))
                .groundingType("COURSE_MATERIAL")
                .questionEmbedding(servletEmbedding)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();

        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(true);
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
                .provenance(checkedAgainstMaterial("Servlet nhận và xử lý HTTP request trong web container."))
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
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(true);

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
                .provenance(checkedAgainstMaterial("Servlet là thành phần xử lý request trên server."))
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
        verify(materialVersions, never()).unchanged(any());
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
        answer.setProvenance(checkProvenance());
        when(embeddingService.generateQueryEmbedding(anyString()))
                .thenReturn(new Embedding(new float[]{1.0f, 0.0f, 0.0f}));

        cacheService.storeVerifiedRagAnswer("CEA201", null, "Servlet là gì?", answer);

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).upsert(any(Query.class), update.capture(), eq(CanonicalTutorAnswer.class));
        org.bson.Document set = update.getValue().getUpdateObject().get("$set", org.bson.Document.class);
        assertThat(set.get("groundingPolicy")).isEqualTo(GroundingPromptRules.POLICY_FINGERPRINT);
        CachedAnswerProvenance stored = (CachedAnswerProvenance) set.get("provenance");
        assertThat(stored.getMaterialVersions()).isEqualTo(MATERIAL_VERSIONS);
        assertThat(stored.getCitedChunkIds()).containsExactly("chunk-servlet-1");
        assertThat(stored.getRemovedUnits()).isZero();
        assertThat(stored.getContentHash()).isEqualTo(CanonicalTutorAnswerCacheService.contentHash(answer.getAnswer()));
    }

    // ---- WP B: an answer is reused only while the evidence behind its check is unchanged ----

    private static final Map<String, String> MATERIAL_VERSIONS = Map.of("mat-servlet-1", "hash-1@2026-12-01T10:00");

    private static AnswerProvenance checkProvenance() {
        return new AnswerProvenance(List.of("chunk-servlet-1", "chunk-jsp-2"), List.of("groq/gpt-oss-120b"),
                List.of("aaaaaaaaaaaa"), List.of("bbbbbbbbbbbb"), List.of("chunk-servlet-1"), 0,
                Instant.parse("2026-12-11T10:00:00Z"), MATERIAL_VERSIONS);
    }

    private static CachedAnswerProvenance checkedAgainstMaterial(String answer) {
        return CachedAnswerProvenance.builder()
                .materialVersions(MATERIAL_VERSIONS)
                .citedChunkIds(List.of("chunk-servlet-1"))
                .contentHash(CanonicalTutorAnswerCacheService.contentHash(answer))
                .build();
    }

    private static CanonicalTutorAnswer exactEntry(String answer, CachedAnswerProvenance provenance) {
        return CanonicalTutorAnswer.builder()
                .id("exact-id")
                .groundingPolicy(GroundingPromptRules.POLICY_FINGERPRINT)
                .courseId("CEA201").classId("").mode("RAG")
                .question("Servlet là gì?").answer(answer).confidence(0.9)
                .sourceEvidence(List.of(RagSourceEvidence.builder().courseId("CEA201").materialId("mat-servlet-1").build()))
                .groundingType("COURSE_MATERIAL")
                .provenance(provenance)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();
    }

    private Optional<CourseRagAnswer> exactLookupOf(CanonicalTutorAnswer entry) {
        when(sharedRedisCache.get(anyString(), anyString(), eq(CachedRagAnswer.class))).thenReturn(Optional.empty());
        when(repository.findById(anyString())).thenReturn(Optional.of(entry));
        return cacheService.lookupExactRagAnswer("CEA201", null, "Servlet là gì?");
    }

    @Test
    void anAnswerIsReusedWhileItsCitedMaterialIsUnchanged() {
        String text = "Servlet là thành phần xử lý request trên server.";
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(true);

        assertThat(exactLookupOf(exactEntry(text, checkedAgainstMaterial(text)))).isPresent();
        ArgumentCaptor<Object> shared = ArgumentCaptor.forClass(Object.class);
        verify(sharedRedisCache).putGrouped(anyString(), anyString(), eq("CEA201"), shared.capture(), any());
        CachedRagAnswer copy = (CachedRagAnswer) shared.getValue();
        assertThat(copy.materialVersions()).isEqualTo(MATERIAL_VERSIONS);
        assertThat(copy.contentHash()).isEqualTo(CanonicalTutorAnswerCacheService.contentHash(copy.answer().getAnswer()));
    }

    /** A reused answer keeps its status: partial when its check removed parts, verified when a senior reviewed it. */
    @Test
    void aReusedAnswerKeepsTheStatusOfItsCheck() {
        String text = "Servlet là thành phần xử lý request trên server.";
        CachedAnswerProvenance partial = checkedAgainstMaterial(text);
        partial.setRemovedUnits(2);
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(true);

        assertThat(exactLookupOf(exactEntry(text, partial)).orElseThrow().getAnswerStatus())
                .isEqualTo(com.ragapi.dto.AnswerStatus.PARTIAL);
        ArgumentCaptor<Object> shared = ArgumentCaptor.forClass(Object.class);
        verify(sharedRedisCache).putGrouped(anyString(), anyString(), eq("CEA201"), shared.capture(), any());
        assertThat(((CachedRagAnswer) shared.getValue()).answer().getAnswerStatus())
                .isEqualTo(com.ragapi.dto.AnswerStatus.PARTIAL);
    }

    @Test
    void aSeniorReviewedAnswerIsVerified() {
        CanonicalTutorAnswer reviewed = exactEntry("Servlet là thành phần xử lý request trên server.", null);
        reviewed.setReviewStatus("SENIOR_APPROVED");

        assertThat(exactLookupOf(reviewed).orElseThrow().getAnswerStatus())
                .isEqualTo(com.ragapi.dto.AnswerStatus.VERIFIED);
    }

    /** The shared Redis copy is JSON: the status survives the round trip. */
    @Test
    void theStatusSurvivesTheSharedCopysJson() throws Exception {
        CourseRagAnswer answer = CourseRagAnswer.builder()
                .answer("Servlet là thành phần xử lý request trên server.")
                .answerStatus(com.ragapi.dto.AnswerStatus.PARTIAL).build();
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();

        CachedRagAnswer read = json.readValue(json.writeValueAsString(
                new CachedRagAnswer(answer, MATERIAL_VERSIONS, "h", false)), CachedRagAnswer.class);

        assertThat(read.answer().getAnswerStatus()).isEqualTo(com.ragapi.dto.AnswerStatus.PARTIAL);
        assertThat(read.materialVersions()).isEqualTo(MATERIAL_VERSIONS);
    }

    @Test
    void anAnswerWhoseCitedMaterialChangedIsNotReused() {
        String text = "Servlet là thành phần xử lý request trên server.";
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(false);

        assertThat(exactLookupOf(exactEntry(text, checkedAgainstMaterial(text)))).isEmpty();
    }

    @Test
    void anAnswerWithoutTheProvenanceOfItsCheckIsNotReused() {
        assertThat(exactLookupOf(exactEntry("Servlet là thành phần xử lý request trên server.", null))).isEmpty();
        verify(materialVersions, never()).unchanged(any());
    }

    @Test
    void contentChangedAfterTheCheckIsNotReused() {
        CachedAnswerProvenance checked = checkedAgainstMaterial("Servlet là thành phần xử lý request trên server.");

        assertThat(exactLookupOf(exactEntry("Servlet là một framework của Spring.", checked))).isEmpty();
        verify(materialVersions, never()).unchanged(any());
    }

    @Test
    void aSeniorAnswerWaitsForANewReviewAfterItsMaterialChanged() {
        CanonicalTutorAnswer reviewed = exactEntry("Servlet là thành phần xử lý request trên server.", null);
        reviewed.setReviewStatus("SENIOR_APPROVED");
        reviewed.setMaterialChangedAt(LocalDateTime.now());

        assertThat(exactLookupOf(reviewed)).isEmpty();
    }

    @Test
    void aSeniorAnswerThatNeverRecordedItsMaterialsIsStillReused() {
        CanonicalTutorAnswer reviewed = exactEntry("Servlet là thành phần xử lý request trên server.", null);
        reviewed.setReviewStatus("SENIOR_CORRECTED");

        assertThat(exactLookupOf(reviewed)).isPresent();
        verify(materialVersions, never()).unchanged(any());
    }

    @Test
    void aSharedRedisCopyIsCheckedLikeAStoredOne() {
        String text = "Servlet là thành phần xử lý request trên server.";
        CourseRagAnswer answer = CourseRagAnswer.builder().answer(text).confidence(0.9)
                .sourceEvidence(List.of(RagSourceEvidence.builder().courseId("CEA201").materialId("mat-servlet-1").build()))
                .groundingType("COURSE_MATERIAL").build();
        when(sharedRedisCache.get(anyString(), anyString(), eq(CachedRagAnswer.class))).thenReturn(Optional.of(
                new CachedRagAnswer(answer, MATERIAL_VERSIONS, CanonicalTutorAnswerCacheService.contentHash(text), false)));
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(false);
        when(repository.findById(anyString())).thenReturn(Optional.empty());

        assertThat(cacheService.lookupExactRagAnswer("CEA201", null, "Servlet là gì?")).isEmpty();
        verify(sharedRedisCache).evict(anyString(), anyString());
    }

    @Test
    void aSharedRedisCopyWithUnchangedMaterialIsReused() {
        String text = "Servlet là thành phần xử lý request trên server.";
        CourseRagAnswer answer = CourseRagAnswer.builder().answer(text).confidence(0.9)
                .sourceEvidence(List.of(RagSourceEvidence.builder().courseId("CEA201").materialId("mat-servlet-1").build()))
                .groundingType("COURSE_MATERIAL").build();
        when(sharedRedisCache.get(anyString(), anyString(), eq(CachedRagAnswer.class))).thenReturn(Optional.of(
                new CachedRagAnswer(answer, MATERIAL_VERSIONS, CanonicalTutorAnswerCacheService.contentHash(text), false)));
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(true);

        assertThat(cacheService.lookupExactRagAnswer("CEA201", null, "Servlet là gì?")).isPresent();
        verify(repository, never()).findById(anyString());
    }

    /** The shared copy written when an answer is stored passes its own content check. */
    @Test
    void theSharedCopyOfAStoredAnswerHashesTheTextItHolds() {
        CourseRagAnswer answer = CourseRagAnswer.builder()
                .answer("**Servlet** là thành phần xử lý request trên server.\n\n\n\nNó chạy trong web container.")
                .confidence(0.9)
                .sourceEvidence(List.of(RagSourceEvidence.builder().courseId("CEA201").materialId("mat-servlet-1").build()))
                .groundingType("COURSE_MATERIAL")
                .build();
        answer.setProvenance(checkProvenance());
        when(embeddingService.generateQueryEmbedding(anyString()))
                .thenReturn(new Embedding(new float[]{1.0f, 0.0f, 0.0f}));

        cacheService.storeVerifiedRagAnswer("CEA201", null, "Servlet là gì?", answer);

        ArgumentCaptor<Object> shared = ArgumentCaptor.forClass(Object.class);
        verify(sharedRedisCache).putGrouped(anyString(), anyString(), eq("CEA201"), shared.capture(), any());
        CachedRagAnswer copy = (CachedRagAnswer) shared.getValue();
        assertThat(copy.contentHash()).isEqualTo(CanonicalTutorAnswerCacheService.contentHash(copy.answer().getAnswer()));
        assertThat(copy.materialVersions()).isEqualTo(MATERIAL_VERSIONS);
    }

    @Test
    void anAnswerWithoutProvenanceIsNotStored() {
        CourseRagAnswer answer = CourseRagAnswer.builder()
                .answer("Servlet là thành phần xử lý request trên server.")
                .confidence(0.9).sources(List.of("mat-1")).groundingType("COURSE_MATERIAL").build();

        cacheService.storeVerifiedRagAnswer("CEA201", null, "Servlet là gì?", answer);

        verify(mongoTemplate, never()).upsert(any(Query.class), any(Update.class), eq(CanonicalTutorAnswer.class));
        verify(sharedRedisCache, never()).putGrouped(anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void aSemanticHitSkipsACloserAnswerWhoseMaterialChanged() {
        Map<String, String> oldVersions = Map.of("mat-servlet-1", "hash-0@2026-11-01T10:00");
        String stale = "Servlet là thành phần xử lý request trên server, bản cũ.";
        CanonicalTutorAnswer closer = semanticEntry("closer-id", stale, servletEmbedding,
                CachedAnswerProvenance.builder().materialVersions(oldVersions)
                        .contentHash(CanonicalTutorAnswerCacheService.contentHash(stale)).build());
        String fresh = "Servlet là thành phần xử lý request trên server.";
        CanonicalTutorAnswer further = semanticEntry("further-id", fresh, List.of(0.98f, 0.02f, 0.0f),
                checkedAgainstMaterial(fresh));
        when(repository.findById(anyString())).thenReturn(Optional.empty());
        when(repository.findByCourseIdAndClassIdAndModeAndExpiresAtAfterOrderByCreatedAtDesc(
                eq("CEA201"), eq(""), eq("RAG"), any(LocalDateTime.class))).thenReturn(List.of(further, closer));
        when(embeddingService.generateQueryEmbedding("Giải thích servlet là gì?"))
                .thenReturn(new Embedding(new float[]{1.0f, 0.0f, 0.0f}));
        when(materialVersions.unchanged(oldVersions)).thenReturn(false);
        when(materialVersions.unchanged(MATERIAL_VERSIONS)).thenReturn(true);

        Optional<CourseRagAnswer> hit = cacheService.lookupRagAnswer(
                "CEA201", null, "Giải thích servlet là gì?", 0.75, List.of("mat-servlet-1"));

        assertThat(hit).isPresent();
        assertThat(hit.get().getCacheHitMetadata().getMatchedCacheId()).isEqualTo("further-id");
    }

    private static CanonicalTutorAnswer semanticEntry(
            String id, String answer, List<Float> embedding, CachedAnswerProvenance provenance) {
        return CanonicalTutorAnswer.builder()
                .groundingPolicy(GroundingPromptRules.POLICY_FINGERPRINT)
                .createdAt(LocalDateTime.now())
                .id(id).courseId("CEA201").classId("").mode("RAG")
                .question("Servlet là gì?").answer(answer).confidence(0.82)
                .sources(List.of("mat-servlet-1"))
                .groundingType("COURSE_MATERIAL")
                .questionEmbedding(embedding)
                .provenance(provenance)
                .expiresAt(LocalDateTime.now().plusHours(24))
                .build();
    }

    /**
     * A material change drops the course's shared Redis entries and its unreviewed answers; a senior
     * answer that cites the material, or never recorded its materials, waits for a new review.
     */
    @Test
    void aMaterialChangeRetiresTheAnswersThatMayRelyOnIt() {
        when(mongoTemplate.remove(any(Query.class), eq(CanonicalTutorAnswer.class)))
                .thenReturn(DeleteResult.acknowledged(3));
        when(mongoTemplate.updateMulti(any(Query.class), any(Update.class), eq(CanonicalTutorAnswer.class)))
                .thenReturn(UpdateResult.acknowledged(1, 1L, null));

        cacheService.onCourseMaterialChanged(new CourseMaterialChangedEvent("CEA201", "mat-servlet-1", "INDEXED"));

        verify(sharedRedisCache).evictGroup(anyString(), eq("CEA201"));
        ArgumentCaptor<Query> removed = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).remove(removed.capture(), eq(CanonicalTutorAnswer.class));
        String removedQuery = removed.getValue().getQueryObject().toJson();
        assertThat(removedQuery).contains("CEA201", "$nin", "SENIOR_APPROVED", "SENIOR_CORRECTED");
        ArgumentCaptor<Query> marked = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> mark = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).updateMulti(marked.capture(), mark.capture(), eq(CanonicalTutorAnswer.class));
        assertThat(marked.getValue().getQueryObject().toJson())
                .contains("provenance.materialVersions.mat-servlet-1", "SENIOR_APPROVED", "materialChangedAt");
        assertThat(mark.getValue().getUpdateObject().get("$set", org.bson.Document.class))
                .containsKey("materialChangedAt");
    }

    @Test
    void aFailedMaterialChangeCleanupDoesNotFailIndexing() {
        when(mongoTemplate.remove(any(Query.class), eq(CanonicalTutorAnswer.class)))
                .thenThrow(new IllegalStateException("mongo down"));

        cacheService.onCourseMaterialChanged(new CourseMaterialChangedEvent("CEA201", "mat-servlet-1", "DELETED"));

        verify(sharedRedisCache).evictGroup(anyString(), eq("CEA201"));
    }

    @Test
    void aNewSeniorReviewRecordsTodaysMaterialVersions() {
        String text = "Servlet là thành phần xử lý request trên server.";
        CanonicalTutorAnswer reviewed = exactEntry(text, checkedAgainstMaterial(text));
        reviewed.setMaterialChangedAt(LocalDateTime.now());
        when(materialVersions.current(MATERIAL_VERSIONS.keySet()))
                .thenReturn(Map.of("mat-servlet-1", "hash-2@2026-12-12T09:00"));

        cacheService.recordReviewAgainstCurrentMaterial(reviewed);

        assertThat(reviewed.getMaterialChangedAt()).isNull();
        assertThat(reviewed.getProvenance().getMaterialVersions())
                .containsExactly(Map.entry("mat-servlet-1", "hash-2@2026-12-12T09:00"));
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
