package com.ragapi.harness.review;
import com.ragapi.service.llm.EmbeddingService;
import com.ragapi.service.cache.SharedRedisCacheService;

import com.ragapi.dto.AnswerProvenance;
import com.ragapi.dto.AnswerStatus;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.dto.TutorCacheHitMetadata;
import com.ragapi.harness.entity.CachedAnswerProvenance;
import com.ragapi.harness.entity.CanonicalTutorAnswer;
import com.ragapi.harness.repository.CanonicalTutorAnswerRepository;
import com.ragapi.harness.turn.TurnPlan;
import com.ragapi.util.EmbeddingSimilarityUtil;
import com.ragapi.harness.util.QuestionOverlapUtil;
import com.ragapi.harness.util.GroundingPromptRules;
import com.ragapi.harness.util.StudentFacingMessages;
import com.ragapi.util.TextSanitizer;
import dev.langchain4j.data.embedding.Embedding;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class CanonicalTutorAnswerCacheService {

    static final double MIN_STORE_CONFIDENCE = 0.6;
    private static final String COURSE_MATERIAL = "COURSE_MATERIAL";
    /**
     * The shared Redis cache holds only answers checked under the current grounding policy: its
     * name carries the policy fingerprint, so a policy change leaves older entries unread. Each
     * value is a {@link CachedRagAnswer} with what the answer was checked against ("-p1").
     */
    static final String EXACT_RAG_CACHE = "tutor-answer-exact-" + GroundingPromptRules.POLICY_FINGERPRINT + "-p1";

    final CanonicalTutorAnswerRepository repository;
    private final EmbeddingService embeddingService;
    private final MongoTemplate mongoTemplate;
    private final SharedRedisCacheService sharedRedisCache;
    private final MaterialVersionService materialVersions;

    @Value("${app.tutor-answer-cache.enabled:true}")
    private boolean enabled;

    /**
     * Reused only when a senior reviewed the answer, or when it passed the grounding check under
     * the current policy ({@link GroundingPromptRules#POLICY_FINGERPRINT}). An entry without that
     * provenance (stored before the check failed closed, or under older rules) is skipped.
     */
    public boolean checkedForGrounding(CanonicalTutorAnswer entry) {
        if (entry == null) return false;
        if (TutorAnswerCacheSeniorService.isSeniorReviewed(entry)) return true;
        return GroundingPromptRules.POLICY_FINGERPRINT.equals(entry.getGroundingPolicy());
    }

    /**
     * Whether a cached answer may be served as checked now. A senior-reviewed answer: unless course
     * material changed after the review and, when it recorded the materials it cites, while they are
     * unchanged. Any other answer: only with the provenance of its check, its content exactly as
     * checked, and every material it cites unchanged since. This reads current material versions,
     * so it runs after the cheaper filters.
     */
    boolean reusable(CanonicalTutorAnswer entry) {
        if (entry == null || !checkedForGrounding(entry)) return false;
        CachedAnswerProvenance provenance = entry.getProvenance();
        Map<String, String> versions = provenance == null ? null : provenance.getMaterialVersions();
        if (TutorAnswerCacheSeniorService.isSeniorReviewed(entry)) {
            if (entry.getMaterialChangedAt() != null) return false;
            return versions == null || versions.isEmpty() || materialVersions.unchanged(versions);
        }
        if (provenance == null || !contentHash(entry.getAnswer()).equals(provenance.getContentHash())) {
            log.info("Tutor answer cache entry {} has no matching provenance; not reused", entry.getId());
            return false;
        }
        if (!materialVersions.unchanged(versions)) {
            log.info("Course material behind tutor answer cache entry {} changed; not reused", entry.getId());
            return false;
        }
        return true;
    }

    private boolean reusable(CachedRagAnswer cached) {
        if (cached == null || cached.answer() == null) return false;
        if (!cached.seniorReviewed() && !contentHash(cached.answer().getAnswer()).equals(cached.contentHash())) {
            return false;
        }
        Map<String, String> versions = cached.materialVersions();
        if (cached.seniorReviewed() && (versions == null || versions.isEmpty())) return true;
        return materialVersions.unchanged(versions);
    }

    /** SHA-256 of an answer as stored. */
    public static String contentHash(String answer) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((answer == null ? "" : answer).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }

    private static CachedRagAnswer cached(CanonicalTutorAnswer entry, CourseRagAnswer answer) {
        CachedAnswerProvenance provenance = entry.getProvenance();
        return new CachedRagAnswer(answer,
                provenance == null || provenance.getMaterialVersions() == null ? Map.of() : provenance.getMaterialVersions(),
                provenance == null ? null : provenance.getContentHash(),
                TutorAnswerCacheSeniorService.isSeniorReviewed(entry));
    }

    /**
     * Course material was indexed or deleted. The shared Redis entries of the course are dropped;
     * unreviewed answers of the course are deleted (they are rewritten and checked again on demand);
     * a senior-reviewed answer that cites the material, or that never recorded which materials it
     * cites, is kept but not reused until a senior reviews it again. A hit is still checked against
     * the current material versions in case an event was missed.
     */
    @EventListener
    public void onCourseMaterialChanged(CourseMaterialChangedEvent event) {
        String courseId = normalizeScope(event == null ? null : event.courseId());
        if (courseId.isBlank()) {
            return;
        }
        try {
            sharedRedisCache.evictGroup(EXACT_RAG_CACHE, courseId);
            List<String> senior = List.of(TutorAnswerCacheSeniorService.STATUS_SENIOR_APPROVED,
                    TutorAnswerCacheSeniorService.STATUS_SENIOR_CORRECTED);
            long deleted = mongoTemplate.remove(Query.query(Criteria.where("courseId").is(courseId)
                    .and("mode").is("RAG").and("reviewStatus").nin(senior)), CanonicalTutorAnswer.class).getDeletedCount();
            Criteria mayCite = event.materialId() == null || event.materialId().isBlank()
                    ? new Criteria()
                    : new Criteria().orOperator(
                            Criteria.where("provenance.materialVersions." + event.materialId()).exists(true),
                            Criteria.where("provenance.materialVersions").exists(false));
            long marked = mongoTemplate.updateMulti(Query.query(new Criteria().andOperator(
                            Criteria.where("courseId").is(courseId).and("mode").is("RAG")
                                    .and("reviewStatus").in(senior).and("materialChangedAt").is(null),
                            mayCite)),
                    new Update().set("materialChangedAt", LocalDateTime.now()), CanonicalTutorAnswer.class).getModifiedCount();
            log.info("Course material {} {} in courseId={}: deleted {} cached answers, {} senior answers need review again",
                    event.materialId(), event.change(), courseId, deleted, marked);
        } catch (Exception error) {
            // Indexing must not fail because of the cache; a hit still checks material versions.
            log.warn("Cannot retire cached answers after a material change in courseId={}: {}", courseId, error.getMessage());
        }
    }

    /** A senior reviewed the answer against the current material: reuse it again, under today's versions. */
    public void recordReviewAgainstCurrentMaterial(CanonicalTutorAnswer entry) {
        if (entry == null) {
            return;
        }
        entry.setMaterialChangedAt(null);
        CachedAnswerProvenance provenance = entry.getProvenance();
        if (provenance != null && provenance.getMaterialVersions() != null && !provenance.getMaterialVersions().isEmpty()) {
            provenance.setMaterialVersions(new java.util.TreeMap<>(materialVersions.current(provenance.getMaterialVersions().keySet())));
        }
    }

    @Value("${app.tutor-answer-cache.ttl-hours:168}")
    private int ttlHours;

    @Value("${app.tutor-answer-cache.semantic-enabled:true}")
    private boolean semanticEnabled;

    @Value("${app.tutor-answer-cache.semantic-min-similarity:0.90}")
    double semanticMinSimilarity;

    @Value("${app.tutor-answer-cache.semantic-min-keyword-overlap:0.45}")
    double semanticMinKeywordOverlap;

    @Value("${app.tutor-answer-cache.semantic-min-source-overlap:0.20}")
    double semanticMinSourceOverlap;

    @Value("${app.tutor-answer-cache.semantic-early-min-similarity:0.92}")
    double semanticEarlyMinSimilarity;

    @Value("${app.tutor-answer-cache.semantic-early-min-keyword-overlap:0.50}")
    double semanticEarlyMinKeywordOverlap;

    @Value("${app.tutor-answer-cache.semantic-early-min-evidence-count:1}")
    int semanticEarlyMinEvidenceCount;

    @Value("${app.tutor-answer-cache.semantic-max-candidates:100}")
    int semanticMaxCandidates;

    @PostConstruct
    void preloadExactRagAnswers() {
        if (!enabled) {
            return;
        }
        try {
            LocalDateTime now = LocalDateTime.now();
            List<CanonicalTutorAnswer> entries =
                    repository.findTop2000ByModeAndExpiresAtAfterOrderByCreatedAtDesc("RAG", now);
            entries.stream()
                    .filter(TutorAnswerCacheSeniorService::isUsableForStudents)
                    .filter(this::checkedForGrounding)
                    .filter(entry -> !StudentFacingMessages.isUnavailableMessage(entry.getAnswer()))
                    .filter(entry -> !StudentFacingMessages.isInsufficientMaterialAnswer(entry.getAnswer()))
                    .filter(entry -> !TextSanitizer.isSystemFailureOrEscalationAnswer(entry.getAnswer()))
                    .filter(entry -> entry.getSourceEvidence() != null && !entry.getSourceEvidence().isEmpty())
                    // Material versions are checked when a preloaded answer is hit, not here.
                    .filter(entry -> TutorAnswerCacheSeniorService.isSeniorReviewed(entry)
                            ? entry.getMaterialChangedAt() == null : entry.getProvenance() != null)
                    .forEach(entry -> rememberExactRagAnswer(
                            entry.getId(),
                            entry.getCourseId(),
                            cached(entry, toRagAnswer(entry)),
                            entry.getExpiresAt()
                    ));
            log.info("Prepared {} exact tutor answers for the shared Redis cache", entries.size());
        } catch (Exception error) {
            log.warn("Cannot preload exact tutor answer cache: {}", error.getMessage());
        }
    }


    public Optional<CourseRagAnswer> lookupRagAnswer(
            String courseId,
            String classId,
            String question,
            double currentConfidence,
            List<String> currentSources
    ) {
        Optional<CourseRagAnswer> exact = lookupExactRagAnswer(courseId, classId, question);
        if (exact.isPresent()) {
            return exact;
        }
        return lookupSemanticRagAnswer(courseId, classId, question, currentConfidence, currentSources);
    }

    public Optional<CourseRagAnswer> lookupExactRagAnswer(String courseId, String classId, String question) {
        return lookupExactRagAnswer(courseId, classId, question, null);
    }

    /**
     * Exact lookup for one teaching-strategy variant. A blank strategy reads the strategy-neutral
     * entries, so answers cached before strategies existed keep working.
     */
    public Optional<CourseRagAnswer> lookupExactRagAnswer(
            String courseId, String classId, String question, String teachingStrategy) {
        return lookupExactByKey(ragKey(courseId, classId, question, teachingStrategy), courseId, classId);
    }

    /**
     * Cached answer for a planned turn, looked up only among entries the planned pipeline wrote for
     * the same action, activities and strategy. A plan that is not shareable (a hint, a check of the
     * student's attempt, a re-teach, or a learner with open questions or personal context) reads nothing.
     */
    public Optional<CourseRagAnswer> lookupPlannedRagAnswer(
            String courseId,
            String classId,
            String question,
            TurnPlan plan,
            double currentConfidence,
            List<String> currentSources
    ) {
        if (plan == null || !plan.shareable()) {
            return Optional.empty();
        }
        String variant = turnVariant(plan);
        Optional<CourseRagAnswer> cached = lookupExactByKey(
                plannedRagKey(courseId, classId, question, plan), courseId, classId);
        if (cached.isEmpty()) {
            cached = earlySemanticLookup(courseId, classId, question, plan.strategyCode(), variant);
        }
        if (cached.isEmpty()) {
            cached = semanticLookup(courseId, classId, question, currentConfidence, currentSources,
                    plan.strategyCode(), variant);
        }
        return cached;
    }

    private Optional<CourseRagAnswer> lookupExactByKey(String key, String courseId, String classId) {
        long lookupStartedNanos = System.nanoTime();
        Optional<CachedRagAnswer> redisAnswer = sharedRedisCache.get(
                EXACT_RAG_CACHE, key, CachedRagAnswer.class);
        if (redisAnswer.isPresent()) {
            CourseRagAnswer answer = redisAnswer.get().answer();
            if (hasSourceEvidence(answer)
                    && !StudentFacingMessages.isInsufficientMaterialAnswer(answer.getAnswer())
                    && reusable(redisAnswer.get())) {
                log.info("Shared Redis exact tutor answer cache hit for courseId={}", courseId);
                incrementReuse(key);
                return Optional.of(withHitMetadata(
                        answer, "EXACT", key, 1.0, lookupStartedNanos, courseId, classId));
            }
            sharedRedisCache.evict(EXACT_RAG_CACHE, key);
        }

        Optional<CanonicalTutorAnswer> exact = lookup(key);
        if (exact.isEmpty()) {
            return Optional.empty();
        }
        CanonicalTutorAnswer entry = exact.get();
        if (!reusable(entry)) {
            return Optional.empty();
        }
        log.info("Exact tutor answer cache hit for courseId={}", courseId);
        CourseRagAnswer answer = toRagAnswer(entry);
        if (!hasSourceEvidence(answer) && !TutorAnswerCacheSeniorService.isSeniorReviewed(entry)) {
            log.info("Exact tutor answer cache requires evidence refresh for courseId={}", courseId);
            return Optional.empty();
        }
        incrementReuse(entry);
        rememberExactRagAnswer(
                key,
                entry.getCourseId(),
                cached(entry, answer),
                entry.getExpiresAt()
        );
        return Optional.of(withHitMetadata(
                answer, "EXACT", key, 1.0, lookupStartedNanos, courseId, classId));
    }

    public Optional<String> lookupCodeAnswer(String courseId, String classId, String question, String code) {
        Optional<CanonicalTutorAnswer> exact = lookup(buildKey(courseId, classId, "CODE", question, code));
        if (exact.isPresent()) {
            incrementReuse(exact.get());
            return exact.map(CanonicalTutorAnswer::getAnswer);
        }
        if (!semanticEnabled || hasText(code)) {
            return Optional.empty();
        }
        return lookupSemanticCodeAnswer(courseId, classId, question);
    }

    /** Stores an answer whose content passed the grounding check under the current policy. */
    public void storeVerifiedRagAnswer(String courseId, String classId, String question, CourseRagAnswer answer) {
        storeVerifiedRagAnswer(courseId, classId, question, answer, null);
    }

    /**
     * Stores an answer whose content passed the grounding check under the current policy; the
     * entry is stamped with {@link GroundingPromptRules#POLICY_FINGERPRINT}. Never call it for an
     * answer that was not checked: it would be reused for other students as checked.
     */
    public void storeVerifiedRagAnswer(
            String courseId, String classId, String question, CourseRagAnswer answer, String teachingStrategy) {
        storeVerified(ragKey(courseId, classId, question, teachingStrategy),
                courseId, classId, question, answer, teachingStrategy, null);
    }

    private void storeVerified(
            String key,
            String courseId,
            String classId,
            String question,
            CourseRagAnswer answer,
            String teachingStrategy,
            String turnVariant
    ) {
        if (!shouldStoreRagAnswer(answer)) {
            return;
        }
        CachedAnswerProvenance provenance = provenanceOf(answer);
        rememberExactRagAnswer(
                key,
                courseId,
                // Hash of the text this copy holds (already cleaned by CourseRagAnswer), not of the stored form.
                new CachedRagAnswer(answer, provenance.getMaterialVersions(), contentHash(answer.getAnswer()), false),
                LocalDateTime.now().plusHours(Math.max(1, ttlHours))
        );
        save(
                key,
                courseId,
                classId,
                "RAG",
                question,
                answer.getAnswer(),
                answer.getConfidence(),
                answer.getSources(),
                answer.getSourceEvidence(),
                answer.getGroundingType(),
                embedQuestion(question),
                normalizeStrategy(teachingStrategy),
                provenance,
                turnVariant
        );
    }

    /** The stored form of the check's provenance; the hash is of the text as stored. */
    private static CachedAnswerProvenance provenanceOf(CourseRagAnswer answer) {
        AnswerProvenance checked = answer.getProvenance();
        return CachedAnswerProvenance.builder()
                .materialVersions(new java.util.TreeMap<>(checked.materialVersions()))
                .retrievedChunkIds(checked.retrievedChunkIds())
                .citedChunkIds(checked.citedChunkIds())
                .writerModels(checked.writerModels())
                .generationFingerprints(checked.generationFingerprints())
                .verificationFingerprints(checked.verificationFingerprints())
                .removedUnits(checked.removedUnits())
                .verifiedAt(checked.verifiedAt() == null ? null
                        : LocalDateTime.ofInstant(checked.verifiedAt(), java.time.ZoneId.systemDefault()))
                .contentHash(contentHash(TextSanitizer.cleanForStudentAnswer(answer.getAnswer())))
                .build();
    }

    /** {@link #storeVerifiedRagAnswer} without waiting for MongoDB. */
    public void storeVerifiedRagAnswerAsync(
            String courseId, String classId, String question, CourseRagAnswer answer, String teachingStrategy) {
        storeVerifiedAsync(ragKey(courseId, classId, question, teachingStrategy),
                courseId, classId, question, answer, teachingStrategy, null);
    }

    /**
     * Stores a checked answer of a planned turn under its own variant, without waiting for MongoDB.
     * Does nothing for a plan that is not shareable, so a hint, a check of the student's attempt, a
     * re-teach or an answer shaped by the learner's own state is never served to anyone else.
     * Never call it for an answer whose lesson did not pass the grounding check.
     */
    public void storePlannedRagAnswerAsync(
            String courseId, String classId, String question, CourseRagAnswer answer, TurnPlan plan) {
        if (plan == null || !plan.shareable()) {
            return;
        }
        storeVerifiedAsync(plannedRagKey(courseId, classId, question, plan),
                courseId, classId, question, answer, plan.strategyCode(), turnVariant(plan));
    }

    private void storeVerifiedAsync(
            String key,
            String courseId,
            String classId,
            String question,
            CourseRagAnswer answer,
            String teachingStrategy,
            String turnVariant
    ) {
        if (!shouldStoreRagAnswer(answer)) {
            return;
        }
        CachedAnswerProvenance provenance = provenanceOf(answer);
        rememberExactRagAnswer(
                key,
                courseId,
                // Hash of the text this copy holds (already cleaned by CourseRagAnswer), not of the stored form.
                new CachedRagAnswer(answer, provenance.getMaterialVersions(), contentHash(answer.getAnswer()), false),
                LocalDateTime.now().plusHours(Math.max(1, ttlHours))
        );
        CompletableFuture.runAsync(() -> {
            try {
                storeVerified(key, courseId, classId, question, answer, teachingStrategy, turnVariant);
            } catch (Exception error) {
                log.warn("Cannot persist tutor answer cache asynchronously for courseId={}: {}",
                        courseId, error.getMessage());
            }
        });
    }

    public void storeCodeAnswer(String courseId, String classId, String question, String code, String answer) {
        if (!shouldStore(answer)) {
            return;
        }
        save(
                buildKey(courseId, classId, "CODE", question, code),
                courseId,
                classId,
                "CODE",
                question,
                answer,
                1.0,
                List.of("CODE"),
                List.of(),
                "AI_GENERAL_KNOWLEDGE",
                hasText(code) ? null : embedQuestion(question),
                null,
                null,
                null
        );
    }

    public Optional<CourseRagAnswer> lookupSemanticRagAnswer(
            String courseId,
            String classId,
            String question,
            double currentConfidence,
            List<String> currentSources
    ) {
        return lookupSemanticRagAnswer(courseId, classId, question, currentConfidence, currentSources, null);
    }

    /** Semantic lookup among the previous path's entries; planned-pipeline entries are never returned here. */
    public Optional<CourseRagAnswer> lookupSemanticRagAnswer(
            String courseId,
            String classId,
            String question,
            double currentConfidence,
            List<String> currentSources,
            String teachingStrategy
    ) {
        return semanticLookup(courseId, classId, question, currentConfidence, currentSources, teachingStrategy, null);
    }

    private Optional<CourseRagAnswer> semanticLookup(
            String courseId,
            String classId,
            String question,
            double currentConfidence,
            List<String> currentSources,
            String teachingStrategy,
            String turnVariant
    ) {
        long lookupStartedNanos = System.nanoTime();
        if (!semanticEnabled || currentConfidence < MIN_STORE_CONFIDENCE) {
            return Optional.empty();
        }
        List<Float> queryEmbedding = embedQuestion(question);
        if (queryEmbedding.isEmpty()) {
            return Optional.empty();
        }
        List<CanonicalTutorAnswer> candidates = loadSemanticCandidates(courseId, classId, "RAG");
        Optional<CanonicalTutorAnswer> best = candidates.stream()
                .filter(entry -> sameStrategy(entry, teachingStrategy))
                .filter(entry -> sameTurnVariant(entry, turnVariant))
                .filter(TutorAnswerCacheSeniorService::isUsableForStudents)
                .filter(this::checkedForGrounding)
                .filter(entry -> isAcademicRagCacheCandidate(entry, question, queryEmbedding, currentConfidence, currentSources))
                .sorted(Comparator.comparingDouble((CanonicalTutorAnswer entry) -> EmbeddingSimilarityUtil.cosineSimilarity(
                        queryEmbedding,
                        entry.getQuestionEmbedding()
                )).reversed())
                .filter(this::reusable)
                .findFirst();
        if (best.isEmpty()) {
            return Optional.empty();
        }
        CanonicalTutorAnswer entry = best.get();
        double similarity = EmbeddingSimilarityUtil.cosineSimilarity(queryEmbedding, entry.getQuestionEmbedding());
        incrementReuse(entry);
        log.info("Semantic tutor answer cache hit for courseId={} matchedQuestion={}",
                courseId,
                entry.getQuestion());
        return Optional.of(withHitMetadata(
                toRagAnswer(entry),
                "SEMANTIC_VERIFIED",
                entry.getId(),
                similarity,
                lookupStartedNanos,
                courseId,
                classId
        ));
    }

    public Optional<CourseRagAnswer> lookupEarlySemanticRagAnswer(
            String courseId,
            String classId,
            String question
    ) {
        return lookupEarlySemanticRagAnswer(courseId, classId, question, null);
    }

    /** Early semantic lookup among the previous path's entries; planned-pipeline entries are never returned here. */
    public Optional<CourseRagAnswer> lookupEarlySemanticRagAnswer(
            String courseId,
            String classId,
            String question,
            String teachingStrategy
    ) {
        return earlySemanticLookup(courseId, classId, question, teachingStrategy, null);
    }

    private Optional<CourseRagAnswer> earlySemanticLookup(
            String courseId,
            String classId,
            String question,
            String teachingStrategy,
            String turnVariant
    ) {
        long lookupStartedNanos = System.nanoTime();
        if (!semanticEnabled) {
            return Optional.empty();
        }
        List<Float> queryEmbedding = embedQuestion(question);
        if (queryEmbedding.isEmpty()) {
            return Optional.empty();
        }
        Optional<CanonicalTutorAnswer> best = loadSemanticCandidates(courseId, classId, "RAG").stream()
                .filter(entry -> sameStrategy(entry, teachingStrategy))
                .filter(entry -> sameTurnVariant(entry, turnVariant))
                .filter(TutorAnswerCacheSeniorService::isUsableForStudents)
                .filter(this::checkedForGrounding)
                .filter(entry -> !StudentFacingMessages.isInsufficientMaterialAnswer(entry.getAnswer()))
                .filter(entry -> isEarlyAcademicRagCacheCandidate(entry, courseId, classId, question, queryEmbedding))
                .sorted(Comparator.comparingDouble((CanonicalTutorAnswer entry) -> EmbeddingSimilarityUtil.cosineSimilarity(
                        queryEmbedding, entry.getQuestionEmbedding())).reversed())
                .filter(this::reusable)
                .findFirst();
        if (best.isEmpty()) {
            return Optional.empty();
        }
        CanonicalTutorAnswer entry = best.get();
        double similarity = EmbeddingSimilarityUtil.cosineSimilarity(queryEmbedding, entry.getQuestionEmbedding());
        incrementReuse(entry);
        log.info("Early semantic tutor answer cache hit courseId={} cacheId={} similarity={}",
                courseId, entry.getId(), similarity);
        return Optional.of(withHitMetadata(
                toRagAnswer(entry),
                "SEMANTIC_EARLY",
                entry.getId(),
                similarity,
                lookupStartedNanos,
                courseId,
                classId
        ));
    }

    private void rememberExactRagAnswer(
            String key,
            String courseId,
            CachedRagAnswer answer,
            LocalDateTime expiresAt
    ) {
        if (key == null || answer == null) {
            return;
        }
        LocalDateTime safeExpiry = expiresAt == null
                ? LocalDateTime.now().plusHours(Math.max(1, ttlHours))
                : expiresAt;
        sharedRedisCache.putGrouped(
                EXACT_RAG_CACHE,
                key,
                normalizeScope(courseId),
                answer,
                Duration.between(LocalDateTime.now(), safeExpiry)
        );
    }

    public void evictExactRagAnswer(String cacheId) {
        if (cacheId == null || cacheId.isBlank()) {
            return;
        }
        sharedRedisCache.evict(EXACT_RAG_CACHE, cacheId.trim());
    }

    public long evictRagAnswersForCourse(String courseId) {
        String normalizedCourseId = normalizeScope(courseId);
        if (normalizedCourseId.isBlank()) {
            return 0L;
        }

        sharedRedisCache.evictGroup(EXACT_RAG_CACHE, normalizedCourseId);

        try {
            long deleted = mongoTemplate.remove(
                    Query.query(Criteria.where("courseId").is(normalizedCourseId).and("mode").is("RAG")),
                    CanonicalTutorAnswer.class
            ).getDeletedCount();
            log.info("Evicted {} persisted tutor RAG cache entries for courseId={}", deleted, normalizedCourseId);
            return deleted;
        } catch (Exception error) {
            log.warn("Cannot evict persisted tutor RAG cache for courseId={}: {}",
                    normalizedCourseId, error.getMessage());
            return 0L;
        }
    }

    private boolean shouldStoreRagAnswer(CourseRagAnswer answer) {
        if (answer == null || !shouldStore(answer.getAnswer())) {
            return false;
        }
        // Reused only while the materials it cites are unchanged: without that record it is not stored.
        if (answer.getProvenance() == null || answer.getProvenance().materialVersions().isEmpty()) {
            log.info("Not caching a tutor answer without the provenance of its grounding check");
            return false;
        }
        if (Boolean.TRUE.equals(answer.getEscalationRecommended())) {
            return false;
        }
        if (!isReusableGroundingType(answer.getGroundingType())) {
            return false;
        }
        return answer.getConfidence() != null && answer.getConfidence() >= MIN_STORE_CONFIDENCE;
    }

    boolean isReusableGroundingType(String groundingType) {
        return COURSE_MATERIAL.equals(groundingType)
                || "SENIOR_APPROVED_KNOWLEDGE".equals(groundingType)
                || "COURSE_MATERIAL_WITH_APPROVED_KNOWLEDGE".equals(groundingType);
    }

    private Optional<CanonicalTutorAnswer> lookup(String key) {
        if (!enabled || key == null || key.isBlank()) {
            return Optional.empty();
        }
        return repository.findById(key)
                .filter(entry -> TutorAnswerCacheSeniorService.isSeniorReviewed(entry)
                        || entry.getExpiresAt() == null || entry.getExpiresAt().isAfter(LocalDateTime.now()))
                .filter(TutorAnswerCacheSeniorService::isUsableForStudents)
                .filter(this::checkedForGrounding)
                .filter(entry -> !StudentFacingMessages.isUnavailableMessage(entry.getAnswer()))
                .filter(entry -> !StudentFacingMessages.isInsufficientMaterialAnswer(entry.getAnswer()))
                .filter(entry -> !TextSanitizer.isSystemFailureOrEscalationAnswer(entry.getAnswer()));
    }

    private CourseRagAnswer toRagAnswer(CanonicalTutorAnswer entry) {
        return CourseRagAnswer.builder()
                .answer(entry.getAnswer())
                .confidence(entry.getConfidence() == null ? 1.0 : entry.getConfidence())
                .sources(entry.getSources() == null ? List.of() : entry.getSources())
                .sourceEvidence(entry.getSourceEvidence() == null ? List.of() : entry.getSourceEvidence())
                .groundingType(entry.getGroundingType() == null ? COURSE_MATERIAL : entry.getGroundingType())
                .escalationRecommended(false)
                .escalationReason(null)
                .answerStatus(statusOf(entry))
                .build();
    }

    /** A reused answer passed the check (or a senior reviewed it): partial when the check removed parts. */
    static AnswerStatus statusOf(CanonicalTutorAnswer entry) {
        if (TutorAnswerCacheSeniorService.isSeniorReviewed(entry)) {
            return AnswerStatus.VERIFIED;
        }
        CachedAnswerProvenance provenance = entry.getProvenance();
        return AnswerStatus.ofCheckedLesson(provenance == null || provenance.getRemovedUnits() == null
                ? 0 : provenance.getRemovedUnits());
    }

    private void save(
            String key,
            String courseId,
            String classId,
            String mode,
            String question,
            String answer,
            Double confidence,
            List<String> sources,
            List<RagSourceEvidence> sourceEvidence,
            String groundingType,
            List<Float> questionEmbedding,
            String teachingStrategy,
            CachedAnswerProvenance provenance,
            String turnVariant
    ) {
        if (!enabled) {
            return;
        }
        // Never overwrite an answer a senior has approved or corrected.
        if (mongoTemplate.exists(Query.query(Criteria.where("_id").is(key).and("reviewStatus").in(
                TutorAnswerCacheSeniorService.STATUS_SENIOR_APPROVED,
                TutorAnswerCacheSeniorService.STATUS_SENIOR_CORRECTED)), CanonicalTutorAnswer.class)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        Update update = new Update()
                .set("courseId", trim(courseId))
                .set("classId", normalizeScope(classId))
                .set("mode", mode)
                .set("question", trim(question))
                .set("answer", TextSanitizer.cleanForStudentAnswer(answer))
                .set("confidence", confidence)
                .set("sources", sources == null ? List.of() : sources)
                .set("sourceEvidence", sourceEvidence == null ? List.of() : sourceEvidence)
                .set("groundingType", groundingType)
                .set("teachingStrategy", teachingStrategy)
                .set("strategyPromptRevision", teachingStrategy == null ? null : STRATEGY_PROMPT_REVISION)
                .set("groundingPolicy", "RAG".equals(mode) ? GroundingPromptRules.POLICY_FINGERPRINT : null)
                .set("provenance", provenance)
                .unset("materialChangedAt")
                .set("questionEmbedding",
                        questionEmbedding == null || questionEmbedding.isEmpty() ? null : questionEmbedding)
                .set("expiresAt", now.plusHours(Math.max(1, ttlHours)))
                .setOnInsert("reviewStatus", TutorAnswerCacheSeniorService.STATUS_ACTIVE)
                .setOnInsert("reuseCount", 0L)
                .setOnInsert("createdAt", now);
        if (turnVariant == null) {
            update.unset("turnVariant");
        } else {
            update.set("turnVariant", turnVariant);
        }
        mongoTemplate.upsert(Query.query(Criteria.where("_id").is(key)), update, CanonicalTutorAnswer.class);
        log.debug("Stored tutor answer cache key={} mode={} courseId={} semantic={}",
                key,
                mode,
                courseId,
                questionEmbedding != null && !questionEmbedding.isEmpty());
    }

    void incrementReuse(CanonicalTutorAnswer entry) {
        if (entry == null || entry.getId() == null) {
            return;
        }
        LocalDateTime reusedAt = LocalDateTime.now();
        entry.setReuseCount(entry.getReuseCount() + 1L);
        entry.setLastReusedAt(reusedAt);
        persistReuseIncrementAsync(entry.getId(), reusedAt);
    }

    void incrementReuse(String cacheId) {
        LocalDateTime reusedAt = LocalDateTime.now();
        persistReuseIncrementAsync(cacheId, reusedAt);
    }

    private void persistReuseIncrementAsync(String cacheId, LocalDateTime reusedAt) {
        CompletableFuture.runAsync(() -> {
            try {
                mongoTemplate.updateFirst(
                        Query.query(Criteria.where("_id").is(cacheId)),
                        new Update().inc("reuseCount", 1L).set("lastReusedAt", reusedAt),
                        CanonicalTutorAnswer.class
                );
            } catch (Exception error) {
                log.warn("Cannot persist cache reuse increment for cacheId={}: {}", cacheId, error.getMessage());
            }
        });
    }

    private CourseRagAnswer withHitMetadata(
            CourseRagAnswer answer,
            String hitType,
            String matchedCacheId,
            double similarity,
            long lookupStartedNanos,
            String courseId,
            String classId
    ) {
        return CourseRagAnswer.builder()
                .answer(answer.getAnswer())
                .confidence(answer.getConfidence())
                .sources(answer.getSources())
                .sourceEvidence(answer.getSourceEvidence())
                .groundingType(answer.getGroundingType())
                .escalationRecommended(answer.getEscalationRecommended())
                .escalationReason(answer.getEscalationReason())
                .answerStatus(answer.getAnswerStatus())
                .cacheHitMetadata(TutorCacheHitMetadata.builder()
                        .hitType(hitType)
                        .matchedCacheId(matchedCacheId)
                        .similarity(similarity)
                        .cacheLookupMs(TutorCacheHitAuditService.elapsedMillis(lookupStartedNanos))
                        .courseId(trim(courseId))
                        .classId(normalizeScope(classId))
                        .build())
                .build();
    }

    private boolean hasSourceEvidence(CourseRagAnswer answer) {
        return answer != null
                && answer.getSourceEvidence() != null
                && !answer.getSourceEvidence().isEmpty();
    }

    public Map<String, Object> diagnostics() {
        Map<String, Object> diagnostics = new java.util.LinkedHashMap<>();
        diagnostics.put("enabled", enabled);
        diagnostics.put("semanticEnabled", semanticEnabled);
        diagnostics.put("exactCacheProvider", "REDIS");
        diagnostics.put("redisEnabled", sharedRedisCache.isEnabled());
        diagnostics.put("redisAvailable", sharedRedisCache.isAvailable());
        diagnostics.put("semanticEarlyMinSimilarity", semanticEarlyMinSimilarity);
        diagnostics.put("semanticEarlyMinKeywordOverlap", semanticEarlyMinKeywordOverlap);
        diagnostics.put("semanticEarlyMinEvidenceCount", semanticEarlyMinEvidenceCount);
        diagnostics.put("semanticVerifiedMinSimilarity", semanticMinSimilarity);
        diagnostics.put("semanticVerifiedMinKeywordOverlap", semanticMinKeywordOverlap);
        diagnostics.put("semanticVerifiedMinSourceOverlap", semanticMinSourceOverlap);
        diagnostics.put("semanticMaxCandidates", semanticMaxCandidates);
        return diagnostics;
    }

    List<Float> embedQuestion(String question) {
        if (!semanticEnabled || question == null || question.isBlank()) {
            return List.of();
        }
        try {
            Optional<Embedding> memoized = embeddingService.findRequestQueryEmbedding(question);
            Embedding embedding = memoized != null && memoized.isPresent()
                    ? memoized.get()
                    : embeddingService.generateQueryEmbedding(question);
            return EmbeddingSimilarityUtil.toFloatList(embedding.vector());
        } catch (Exception error) {
            log.warn("Failed to embed question for semantic tutor cache: {}", error.getMessage());
            return List.of();
        }
    }

    private boolean shouldStore(String answer) {
        if (!enabled || answer == null || answer.isBlank()) {
            return false;
        }
        return !StudentFacingMessages.isUnavailableMessage(answer)
                && !StudentFacingMessages.isInsufficientMaterialAnswer(answer)
                && !TextSanitizer.isSystemFailureOrEscalationAnswer(answer);
    }

    /**
     * Revision of the strategy prompt a strategy variant was written under. Before revision 2 the
     * token budget always cut the strategy out of the prompt, so older variants were never written
     * in their strategy and are not reused for it.
     */
    static final int STRATEGY_PROMPT_REVISION = 2;

    /** The strategy rides in the key's code slot, so a neutral (blank) strategy keeps the old key. */
    static String ragKey(String courseId, String classId, String question, String teachingStrategy) {
        String strategy = normalizeStrategy(teachingStrategy);
        return buildKey(courseId, classId, "RAG", question,
                strategy == null ? null : "strategy:" + strategy + ":r" + STRATEGY_PROMPT_REVISION);
    }

    static String normalizeStrategy(String teachingStrategy) {
        return teachingStrategy == null || teachingStrategy.isBlank()
                ? null
                : teachingStrategy.trim().toUpperCase(Locale.ROOT);
    }

    /** Revision of the planned turn pipeline's answers; raise it when its writer contract changes. */
    static final int TURN_PIPELINE_REVISION = 1;

    /**
     * Cache variant of a planned turn: pipeline revision, action and the activities that change the
     * answer's content (probe, long quiz, deep study). Null without a plan (the previous path).
     */
    static String turnVariant(TurnPlan plan) {
        if (plan == null || plan.action() == null) {
            return null;
        }
        StringBuilder variant = new StringBuilder("tp").append(TURN_PIPELINE_REVISION)
                .append(':').append(plan.action().name());
        if (plan.probeAllowed()) {
            variant.append("+probe");
        }
        if (plan.longQuizRequested()) {
            variant.append("+quiz");
        }
        if (plan.deepStudyRequested()) {
            variant.append("+deep");
        }
        return variant.toString();
    }

    /** Exact key of a planned turn's answer: never equal to a key of the previous path. */
    static String plannedRagKey(String courseId, String classId, String question, TurnPlan plan) {
        String strategy = normalizeStrategy(plan.strategyCode());
        return buildKey(courseId, classId, "RAG", question, "turn:" + turnVariant(plan)
                + (strategy == null ? "" : ":strategy:" + strategy + ":r" + STRATEGY_PROMPT_REVISION));
    }

    /** Previous-path lookups (variant null) never return planned-pipeline entries, and the reverse. */
    static boolean sameTurnVariant(CanonicalTutorAnswer entry, String turnVariant) {
        return java.util.Objects.equals(entry.getTurnVariant(), turnVariant);
    }

    static boolean sameStrategy(CanonicalTutorAnswer entry, String teachingStrategy) {
        String strategy = normalizeStrategy(teachingStrategy);
        return java.util.Objects.equals(normalizeStrategy(entry.getTeachingStrategy()), strategy)
                && (strategy == null || Integer.valueOf(STRATEGY_PROMPT_REVISION).equals(entry.getStrategyPromptRevision()));
    }

    static String buildKey(String courseId, String classId, String mode, String question, String codeSnippet) {
        String payload = normalizePart(courseId)
                + "|" + normalizePart(classId)
                + "|" + normalizePart(mode)
                + "|" + normalizePart(question)
                + "|" + normalizePart(codeSnippet);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot build tutor answer cache key", error);
        }
    }

    private static String normalizePart(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return TextSanitizer.normalizeAccentInsensitive(value.trim()).toLowerCase(Locale.ROOT);
    }

    static String normalizeScope(String value) {
        return value == null ? "" : value.trim();
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }


    private Optional<String> lookupSemanticCodeAnswer(String courseId, String classId, String question) {
        List<Float> queryEmbedding = embedQuestion(question);
        if (queryEmbedding.isEmpty()) {
            return Optional.empty();
        }
        List<CanonicalTutorAnswer> candidates = loadSemanticCandidates(courseId, classId, "CODE");
        Optional<CanonicalTutorAnswer> best = candidates.stream()
                .filter(TutorAnswerCacheSeniorService::isUsableForStudents)
                .filter(this::checkedForGrounding)
                .filter(entry -> entry.getQuestionEmbedding() != null && !entry.getQuestionEmbedding().isEmpty())
                .filter(entry -> EmbeddingSimilarityUtil.cosineSimilarity(queryEmbedding, entry.getQuestionEmbedding())
                        >= semanticMinSimilarity)
                .filter(entry -> QuestionOverlapUtil.keywordOverlapRatio(question, entry.getQuestion())
                        >= semanticMinKeywordOverlap)
                .max(Comparator.comparingDouble(entry -> EmbeddingSimilarityUtil.cosineSimilarity(
                        queryEmbedding,
                        entry.getQuestionEmbedding()
                )));
        best.ifPresent(this::incrementReuse);
        return best.map(CanonicalTutorAnswer::getAnswer);
    }

    private List<CanonicalTutorAnswer> loadSemanticCandidates(String courseId, String classId, String mode) {
        List<CanonicalTutorAnswer> candidates = repository.findByCourseIdAndClassIdAndModeAndExpiresAtAfterOrderByCreatedAtDesc(
                normalizeScope(courseId),
                normalizeScope(classId),
                mode,
                LocalDateTime.now()
        );
        if (candidates.size() <= semanticMaxCandidates) {
            return candidates;
        }
        return candidates.subList(0, semanticMaxCandidates);
    }

    private boolean isAcademicRagCacheCandidate(
            CanonicalTutorAnswer entry,
            String question,
            List<Float> queryEmbedding,
            double currentConfidence,
            List<String> currentSources
    ) {
        if (entry.getQuestionEmbedding() == null || entry.getQuestionEmbedding().isEmpty()) {
            return false;
        }
        if (!isReusableGroundingType(entry.getGroundingType())) {
            return false;
        }
        if (entry.getConfidence() == null || entry.getConfidence() < MIN_STORE_CONFIDENCE) {
            return false;
        }
        if (currentConfidence < MIN_STORE_CONFIDENCE) {
            return false;
        }
        double similarity = EmbeddingSimilarityUtil.cosineSimilarity(queryEmbedding, entry.getQuestionEmbedding());
        if (similarity < semanticMinSimilarity) {
            return false;
        }
        double keywordOverlap = QuestionOverlapUtil.keywordOverlapRatio(question, entry.getQuestion());
        if (keywordOverlap < semanticMinKeywordOverlap) {
            return false;
        }
        double sourceOverlap = QuestionOverlapUtil.sourceOverlapRatio(currentSources, entry.getSources());
        if (sourceOverlap < semanticMinSourceOverlap) {
            return false;
        }
        return true;
    }

    private boolean isEarlyAcademicRagCacheCandidate(
            CanonicalTutorAnswer entry,
            String courseId,
            String classId,
            String question,
            List<Float> queryEmbedding
    ) {
        if (entry.getQuestionEmbedding() == null || entry.getQuestionEmbedding().isEmpty()
                || !isReusableGroundingType(entry.getGroundingType())
                || entry.getConfidence() == null
                || entry.getConfidence() < MIN_STORE_CONFIDENCE) {
            return false;
        }
        if (!normalizeScope(courseId).equals(normalizeScope(entry.getCourseId()))
                || !normalizeScope(classId).equals(normalizeScope(entry.getClassId()))) {
            return false;
        }
        if (entry.getSources() == null || entry.getSources().isEmpty()
                || entry.getSourceEvidence() == null
                || entry.getSourceEvidence().size() < Math.max(1, semanticEarlyMinEvidenceCount)) {
            return false;
        }
        boolean evidenceMatchesScope = entry.getSourceEvidence().stream()
                .filter(java.util.Objects::nonNull)
                .allMatch(evidence -> (evidence.getCourseId() == null
                        || normalizeScope(courseId).equals(normalizeScope(evidence.getCourseId())))
                        && evidence.getMaterialId() != null
                        && !evidence.getMaterialId().isBlank()
                        && entry.getSources().stream()
                        .filter(java.util.Objects::nonNull)
                        .anyMatch(source -> source.contains(evidence.getMaterialId())));
        if (!evidenceMatchesScope) {
            return false;
        }
        double similarity = EmbeddingSimilarityUtil.cosineSimilarity(queryEmbedding, entry.getQuestionEmbedding());
        return similarity >= semanticEarlyMinSimilarity
                && QuestionOverlapUtil.keywordOverlapRatio(question, entry.getQuestion())
                >= semanticEarlyMinKeywordOverlap;
    }

}
