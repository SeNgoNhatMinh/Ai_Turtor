package com.ragapi.harness.review;
import static com.ragapi.util.ValidationUtils.requireText;
import com.ragapi.harness.adaptive.AdaptiveReviewEvidence.EvidenceFacts;
import com.ragapi.harness.adaptive.AdaptiveReviewEvidence.GradedAttempt;
import com.ragapi.harness.directive.PedagogicalDirectiveService;
import com.ragapi.service.course.ClassRosterService;
import com.ragapi.service.llm.OpenRouterChatService;
import com.ragapi.service.notification.RealtimeEventService;
import com.ragapi.service.notification.UserNotificationService;
import com.ragapi.harness.adaptive.AdaptiveReviewSettings;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ragapi.dto.AdaptiveLearningReviewDecisionRequest;
import com.ragapi.dto.AdaptiveStudentLabelOverview;
import com.ragapi.dto.PedagogicalDirectiveRequest;
import com.ragapi.dto.StudentCourseLearningSummary;
import com.ragapi.dto.TeachingStrategyRecommendation;
import com.ragapi.harness.entity.AdaptiveLearningReview;
import com.ragapi.entity.AiConversation;
import com.ragapi.entity.AiMessage;
import com.ragapi.entity.CourseEnrollment;
import com.ragapi.harness.entity.PedagogicalDirective;
import com.ragapi.harness.entity.TeachingBehavior;
import com.ragapi.harness.repository.AdaptiveLearningReviewRepository;
import com.ragapi.repository.AiConversationRepository;
import com.ragapi.repository.AiMessageRepository;
import com.ragapi.repository.ClassSectionRepository;
import com.ragapi.repository.CourseEnrollmentRepository;
import com.ragapi.harness.adaptive.AdaptiveReviewPrompts;
import com.ragapi.harness.adaptive.CourseLearningHistory;
import com.ragapi.harness.behavior.BehaviorActor;
import com.ragapi.harness.behavior.StudentTeachingProfileService;
import com.ragapi.harness.behavior.TeachingBehaviorService;
import com.ragapi.harness.behavior.TeachingStrategyCatalog;
import com.ragapi.harness.behavior.TeachingStrategyRecommendationParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Async;

import java.time.LocalDateTime;
import java.util.*;

import static com.ragapi.harness.adaptive.AdaptiveCycleWindows.*;
import static com.ragapi.harness.adaptive.AdaptiveDirectiveTexts.*;
import static com.ragapi.harness.adaptive.AdaptiveReviewEvidence.*;
import static com.ragapi.harness.adaptive.AdaptiveReviewPolicy.*;
import static com.ragapi.harness.adaptive.AdaptiveReviewValues.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdaptiveLearningReviewService {
    /** Stored trigger label; kept for existing reviews and the teacher UI. */
    public static final String TRIGGER_CYCLE = "CYCLE_10";
    public static final String TRIGGER_EARLY_REPEATED_MISTAKES = "EARLY_REPEATED_MISTAKES";
    public static final String TRIGGER_EARLY_CONSISTENT_SUCCESS = "EARLY_CONSISTENT_SUCCESS";
    private static final Set<String> DECISIONS = Set.of("APPROVE", "MODIFY", "REJECT");

    private final AdaptiveLearningReviewRepository reviewRepository;
    private final CourseEnrollmentRepository enrollmentRepository;
    private final ClassSectionRepository classSectionRepository;
    private final ClassRosterService classRosterService;
    private final RealtimeEventService realtimeEvents;
    private final AiConversationRepository conversationRepository;
    private final AiMessageRepository messageRepository;
    private final OpenRouterChatService chatService;
    private final ObjectMapper objectMapper;
    private final PedagogicalDirectiveService directiveService;
    private final TeachingBehaviorService behaviorService;
    private final StudentTeachingProfileService profileService;
    private final AdaptiveReviewSettings settings;
    private final UserNotificationService notifications;

    /** Unit tests may build the service without the settings bean; production always injects it. */
    private AdaptiveReviewSettings settings() {
        return settings == null ? AdaptiveReviewSettings.defaults() : settings;
    }

    /**
     * Called after a student question (and its answer) is durably saved. Every
     * {@link #CYCLE_SIZE} questions a student asks within one course triggers an
     * AI review for that student in that course only; counts never mix across
     * courses. Reviews are idempotent per student/course/question count, and a
     * failed LLM assessment never affects the chat flow.
     */
    @Async("adaptiveReviewExecutor")
    public void onStudentQuestionAnswered(String studentId, String courseId, String classId) {
        if (studentId == null || studentId.isBlank() || courseId == null || courseId.isBlank()) return;
        String safeStudentId = studentId.trim();
        String safeCourseId = courseId.trim();
        try {
            List<AiConversation> conversations =
                    conversationRepository.findByUserIdAndCourseId(safeStudentId, safeCourseId);
            List<String> conversationIds = conversations.stream()
                    .map(AiConversation::getId)
                    .filter(id -> id != null && !id.isBlank())
                    .toList();
            if (conversationIds.isEmpty()) return;

            long totalQuestions = messageRepository.countByConversationIdInAndRole(conversationIds, "STUDENT");
            if (totalQuestions == 0) return;
            // Evaluate the latest completed 10-question milestone. If the exact
            // milestone event was missed (deploy gap, async failure), the next
            // question catches up instead of losing that cycle forever — the
            // support level must be able to move both ways at every milestone.
            int questionCount = (int) (totalQuestions - (totalQuestions % CYCLE_SIZE));
            if (questionCount == 0) return;
            if (reviewRepository.findByStudentIdAndCourseIdAndQuestionCount(
                    safeStudentId, safeCourseId, questionCount).isPresent()) return;
            // Legacy session-based reviews may already cover the same numeric cycle.
            if (reviewRepository.findByStudentIdAndCourseIdAndCompletedSessionCount(
                    safeStudentId, safeCourseId, questionCount).isPresent()) return;

            String effectiveClassId = (classId != null && !classId.isBlank())
                    ? classId.trim()
                    : latestClassId(conversations);
            String currentLevel = directiveService.resolveSupportLevel(
                    safeStudentId, safeCourseId, effectiveClassId);
            List<AiMessage> cycleMessages = latestCycle(sortedCourseMessages(conversationIds));
            createReview(safeStudentId, safeCourseId, effectiveClassId, questionCount,
                    cycleMessages, currentLevel, TRIGGER_CYCLE);
        } catch (Exception error) {
            // Review processing must not make asking a question fail.
            log.error("Adaptive learning review failed for student {} in course {}: {}",
                    safeStudentId, safeCourseId, error.getMessage(), error);
        }
    }

    /**
     * Layer 1 (event-based detection, no LLM): called after an
     * understanding-check answer is stored. Lightweight rules look for
     * repeated mistakes inside the open cycle — at least
     * {@link #EARLY_SAME_CONCEPT_WRONG_THRESHOLD} wrong answers on the same
     * concept, or {@link #EARLY_TOTAL_WRONG_THRESHOLD} wrong answers overall.
     * A single wrong answer is only recorded as evidence. When a rule fires,
     * an early adaptive review runs immediately instead of waiting for the
     * 10-question milestone; at most one early review runs per open cycle.
     */
    @Async("adaptiveReviewExecutor")
    public void onUnderstandingCheckRecorded(String studentId, String courseId, String classId) {
        if (studentId == null || studentId.isBlank() || courseId == null || courseId.isBlank()) return;
        String safeStudentId = studentId.trim();
        String safeCourseId = courseId.trim();
        try {
            List<AiConversation> conversations =
                    conversationRepository.findByUserIdAndCourseId(safeStudentId, safeCourseId);
            List<String> conversationIds = conversations.stream()
                    .map(AiConversation::getId)
                    .filter(id -> id != null && !id.isBlank())
                    .toList();
            if (conversationIds.isEmpty()) return;

            long totalQuestions = messageRepository.countByConversationIdInAndRole(conversationIds, "STUDENT");
            // Exact milestones are handled by the regular cycle review.
            if (totalQuestions == 0 || totalQuestions % CYCLE_SIZE == 0) return;
            long openCycleStart = totalQuestions - (totalQuestions % CYCLE_SIZE);

            List<AiMessage> window = openCycle(sortedCourseMessages(conversationIds), totalQuestions);
            // After an earlier review in this cycle, only answers recorded since
            // then count, so one burst of mistakes cannot re-trigger forever.
            var latestCycleReview = reviewRepository
                    .findByStudentIdAndCourseIdOrderByCreatedAtDesc(safeStudentId, safeCourseId)
                    .stream()
                    .filter(review -> review.getQuestionCount() != null
                            && review.getQuestionCount() > openCycleStart
                            && review.getQuestionCount() <= totalQuestions)
                    .findFirst();
            LocalDateTime reviewedAt = latestCycleReview.map(AdaptiveLearningReview::getCreatedAt).orElse(null);
            boolean reviewedInCycle = latestCycleReview.isPresent();

            Map<String, Long> wrongByConcept = new LinkedHashMap<>();
            long totalWrong = 0;
            long totalCorrect = 0;
            for (GradedAttempt graded : gradedAttempts(window)) {
                // An easier re-check after a re-teach is the same gap, not a new one.
                if (graded.recheck()) continue;
                var attempt = graded.attempt();
                if (reviewedInCycle && (reviewedAt == null || attempt.getAnsweredAt() == null
                        || !attempt.getAnsweredAt().isAfter(reviewedAt))) {
                    continue;
                }
                if (Boolean.TRUE.equals(attempt.getCorrect())) {
                    totalCorrect++;
                } else if (Boolean.FALSE.equals(attempt.getCorrect())) {
                    totalWrong++;
                    wrongByConcept.merge(normalizeConceptKey(attempt), 1L, Long::sum);
                }
            }
            var thresholds = settings().thresholds();
            boolean repeatedSameConcept = wrongByConcept.values().stream()
                    .anyMatch(count -> count >= thresholds.earlySameConceptWrong());
            long wrongThreshold = reviewedInCycle
                    ? Math.min(thresholds.earlySameConceptWrong(), thresholds.earlyTotalWrong())
                    : thresholds.earlyTotalWrong();
            boolean struggling = repeatedSameConcept || totalWrong >= wrongThreshold;
            boolean consistentSuccess = totalWrong == 0 && totalCorrect >= thresholds.earlyCorrectStreak();
            if (!struggling && !consistentSuccess) return;

            String effectiveClassId = (classId != null && !classId.isBlank())
                    ? classId.trim()
                    : latestClassId(conversations);
            String currentLevel = directiveService.resolveSupportLevel(
                    safeStudentId, safeCourseId, effectiveClassId);
            // Nothing to raise when the student is already at the top level.
            if (!struggling && "CHALLENGE".equals(normalizeLevel(currentLevel, "STANDARD"))) return;
            String trigger = struggling ? TRIGGER_EARLY_REPEATED_MISTAKES : TRIGGER_EARLY_CONSISTENT_SUCCESS;
            log.info("Early adaptive review triggered for student {} in course {}: trigger={}, "
                            + "correctAnswers={}, wrongAnswers={}, byConcept={}, totalQuestions={}",
                    safeStudentId, safeCourseId, trigger, totalCorrect, totalWrong, wrongByConcept, totalQuestions);
            createReview(safeStudentId, safeCourseId, effectiveClassId, (int) totalQuestions,
                    window, currentLevel, trigger);
        } catch (Exception error) {
            log.error("Early adaptive review detection failed for student {} in course {}: {}",
                    safeStudentId, safeCourseId, error.getMessage(), error);
        }
    }

    private List<AiMessage> sortedCourseMessages(List<String> conversationIds) {
        return chronologicalChat(messageRepository.findByConversationIdInOrderByCreatedAtAsc(conversationIds));
    }

    private void createReview(String studentId, String courseId, String classId, int questionCount,
                              List<AiMessage> cycleMessages, String currentSupportLevel, String triggerType) {
        LocalDateTime now = LocalDateTime.now();
        List<Map<String, Object>> evidence = buildEvidence(cycleMessages);
        EvidenceFacts facts = evidenceFacts(evidence);
        AssessmentParse parsed = parseAssessment(courseId, currentSupportLevel, facts, evidence);
        Map<String, Object> assessment = parsed.assessment();
        String failure = parsed.failure();

        if (failure == null) assessment.put("confidencePercent", facts.confidencePercent());
        // The prompt contract has no overallPercent: the backend derives it
        // from the three learning dimensions so the UI keeps one summary score.
        assessment.put("overallPercent", Math.round(
                (number(assessment.get("knowledgePercent"), 0)
                        + number(assessment.get("practicePercent"), 0)
                        + number(assessment.get("independencePercent"), 0)) / 3.0f));
        AdaptiveLearningReview previousReview = reviewRepository
                .findByStudentIdAndCourseIdOrderByCreatedAtDesc(studentId, courseId)
                .stream().findFirst().orElse(null);
        String suggested = failure == null
                ? decideTargetLevel(assessment, currentSupportLevel, previousReview, facts,
                        settings().thresholds())
                : normalizeLevel(currentSupportLevel, "STANDARD");
        AdaptiveLearningReview review = AdaptiveLearningReview.builder()
                .id(UUID.randomUUID().toString())
                .studentId(studentId)
                .courseId(courseId)
                .classId(classId)
                .triggerType(triggerType == null ? TRIGGER_CYCLE : triggerType)
                .questionCount(questionCount)
                .completedSessionCount(questionCount)
                .sessionIds(evidence.stream()
                        .map(item -> String.valueOf(item.get("conversationId")))
                        .distinct()
                        .toList())
                .status("PENDING")
                .currentSupportLevel(normalizeLevel(currentSupportLevel, "STANDARD"))
                .suggestedSupportLevel(suggested)
                .overallPercent(number(assessment.get("overallPercent"), 0))
                .knowledgePercent(number(assessment.get("knowledgePercent"), 0))
                .practicePercent(number(assessment.get("practicePercent"), 0))
                .independencePercent(number(assessment.get("independencePercent"), 0))
                .confidencePercent(number(assessment.get("confidencePercent"), 0))
                .summary(string(assessment.get("summary"), "Chưa có tóm tắt đánh giá."))
                .strengths(strings(assessment.get("strengths")))
                .knowledgeGaps(strings(assessment.get("knowledgeGaps")))
                .teachingRecommendations(List.of())
                .strategyRecommendations(List.of())
                .learnsBestWith(strings(assessment.get("learnsBestWith")))
                .struggleSignals(strings(assessment.get("struggleSignals")))
                .evidence(evidence)
                .evaluationError(failure)
                .assessmentVersion(AdaptiveReviewPrompts.ASSESSMENT_VERSION)
                .createdAt(now)
                .updatedAt(now)
                .build();
        applyParsedRecommendations(review, assessment);
        AdaptiveLearningReview saved = reviewRepository.save(review);
        log.info("Adaptive learning review created: student={}, course={}, questionCount={}, "
                        + "suggestedLevel={}, confidence={}%",
                studentId, courseId, questionCount, saved.getSuggestedSupportLevel(),
                saved.getConfidencePercent());
        scoreBehaviorsUsedSincePreviousReview(saved, previousReview, facts);
        boolean applied = applySupportLevelAutomatically(saved);
        publishReviewCreated(saved, applied, facts);
        if (failure != null) {
            // AdaptiveReviewRepairScheduler retries PENDING+evaluationError reviews automatically.
            log.info("Adaptive review {} saved incomplete; background repair will retry the assessment",
                    saved.getId());
        }
    }

    /**
     * Re-run the LLM assessment for a PENDING review that failed JSON parsing
     * (or any evaluationError). Updates the same review document in place.
     */
    public AdaptiveLearningReview retryEvaluation(String reviewId) {
        AdaptiveLearningReview review = get(reviewId);
        if (!"PENDING".equalsIgnoreCase(review.getStatus())) {
            throw new IllegalStateException("Chỉ chạy lại được đánh giá đang chờ nhận xét");
        }
        List<Map<String, Object>> evidence = review.getEvidence() == null ? List.of() : review.getEvidence();
        EvidenceFacts facts = evidenceFacts(evidence);
        AssessmentParse parsed = parseAssessment(
                review.getCourseId(), review.getCurrentSupportLevel(), facts, evidence);
        Map<String, Object> assessment = parsed.assessment();
        if (parsed.failure() == null) {
            assessment.put("confidencePercent", facts.confidencePercent());
        }
        assessment.put("overallPercent", Math.round(
                (number(assessment.get("knowledgePercent"), 0)
                        + number(assessment.get("practicePercent"), 0)
                        + number(assessment.get("independencePercent"), 0)) / 3.0f));
        AdaptiveLearningReview previousReview = reviewRepository
                .findByStudentIdAndCourseIdOrderByCreatedAtDesc(review.getStudentId(), review.getCourseId())
                .stream()
                .filter(item -> !Objects.equals(item.getId(), review.getId()))
                .findFirst()
                .orElse(null);
        String suggested = parsed.failure() == null
                ? decideTargetLevel(assessment, review.getCurrentSupportLevel(), previousReview, facts,
                        settings().thresholds())
                : normalizeLevel(review.getCurrentSupportLevel(), "STANDARD");

        review.setSuggestedSupportLevel(suggested);
        review.setOverallPercent(number(assessment.get("overallPercent"), 0));
        review.setKnowledgePercent(number(assessment.get("knowledgePercent"), 0));
        review.setPracticePercent(number(assessment.get("practicePercent"), 0));
        review.setIndependencePercent(number(assessment.get("independencePercent"), 0));
        review.setConfidencePercent(number(assessment.get("confidencePercent"), 0));
        review.setSummary(string(assessment.get("summary"), "Chưa có tóm tắt đánh giá."));
        review.setStrengths(strings(assessment.get("strengths")));
        review.setKnowledgeGaps(strings(assessment.get("knowledgeGaps")));
        applyParsedRecommendations(review, assessment);
        review.setLearnsBestWith(strings(assessment.get("learnsBestWith")));
        review.setStruggleSignals(strings(assessment.get("struggleSignals")));
        review.setEvaluationError(parsed.failure());
        review.setAssessmentVersion(AdaptiveReviewPrompts.ASSESSMENT_VERSION);
        review.setUpdatedAt(LocalDateTime.now());
        AdaptiveLearningReview saved = reviewRepository.save(review);
        if (parsed.failure() == null) {
            boolean applied = applySupportLevelAutomatically(saved);
            // The first attempt failed, so the teacher has not heard about this decision yet.
            if (!Objects.equals(normalizeLevel(saved.getSuggestedSupportLevel(), "STANDARD"),
                    normalizeLevel(saved.getCurrentSupportLevel(), "STANDARD"))) {
                publishReviewCreated(saved, applied, facts);
            }
        }
        attachStudentIdentity(saved);
        return saved;
    }

    /**
     * Re-assess a PENDING review written by an older prompt. Only the newest
     * review of the student in the course runs again: re-assessing an older one
     * would replace the AI strategies of the current cycle with stale ones.
     *
     * @return true when the LLM assessment ran again
     */
    public boolean reassessIfStale(AdaptiveLearningReview review) {
        if (review == null || !"PENDING".equalsIgnoreCase(review.getStatus())) return false;
        Integer version = review.getAssessmentVersion();
        if (version != null && version >= AdaptiveReviewPrompts.ASSESSMENT_VERSION) return false;
        boolean newest = reviewRepository
                .findByStudentIdAndCourseIdOrderByCreatedAtDesc(review.getStudentId(), review.getCourseId())
                .stream().findFirst()
                .map(latest -> Objects.equals(latest.getId(), review.getId()))
                .orElse(false);
        if (!newest) {
            review.setAssessmentVersion(AdaptiveReviewPrompts.ASSESSMENT_VERSION);
            reviewRepository.save(review);
            return false;
        }
        retryEvaluation(review.getId());
        return true;
    }

    private record AssessmentParse(Map<String, Object> assessment, String failure) {}

    private AssessmentParse parseAssessment(
            String courseId, String currentSupportLevel, EvidenceFacts facts, List<Map<String, Object>> evidence) {
        String prompt = AdaptiveReviewPrompts.assessmentPrompt(courseId, currentSupportLevel, facts, evidence);
        Exception lastError = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                String attemptPrompt = attempt == 1 ? prompt : prompt + """

                        CRITICAL RETRY #%d: Your previous reply was not usable.
                        Return ONLY one raw JSON object. No markdown fences, no <think> tags,
                        no commentary, no text before or after the JSON.
                        """.formatted(attempt);
                return new AssessmentParse(parseAssessmentRaw(chatService.generateUtility(attemptPrompt)), null);
            } catch (Exception error) {
                lastError = error;
                log.warn("Adaptive review JSON parse failed on attempt {}/3: {}", attempt, safeMessage(error));
                if (attempt < 3) {
                    try {
                        Thread.sleep(1_500L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        log.warn("Adaptive review JSON parse exhausted retries: {}", safeMessage(lastError));
        return new AssessmentParse(
                fallbackAssessment(currentSupportLevel),
                "Đánh giá tự động đang được hệ thống chạy lại. Giảng viên chỉ cần đọc kết quả khi sẵn sàng.");
    }

    private Map<String, Object> parseAssessmentRaw(String raw) throws Exception {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Empty LLM response");
        }
        String json = extractJson(raw);
        Map<String, Object> assessment = objectMapper.readValue(json, new TypeReference<>() {});
        validateAssessment(assessment);
        return assessment;
    }

    /**
     * Learning loop: behaviors the tutor applied since the previous review
     * count as successful when understanding rose or mistakes fell.
     */
    private void scoreBehaviorsUsedSincePreviousReview(
            AdaptiveLearningReview review, AdaptiveLearningReview previousReview, EvidenceFacts facts) {
        try {
            List<String> used = profileService.takeUsedBehaviorIds(review.getStudentId(), review.getCourseId());
            if (used.isEmpty() || previousReview == null) return;
            if (review.getEvaluationError() != null && !review.getEvaluationError().isBlank()) return;
            boolean success = behaviorOutcomeSucceeded(review, previousReview, facts);
            behaviorService.recordOutcome(used, success);
        } catch (Exception error) {
            log.warn("Could not score teaching behaviors for review {}: {}", review.getId(), error.getMessage());
        }
    }

    static boolean behaviorOutcomeSucceeded(
            AdaptiveLearningReview review, AdaptiveLearningReview previousReview, EvidenceFacts facts) {
        int knowledgeNow = percentOrZero(review.getKnowledgePercent());
        int knowledgeBefore = percentOrZero(previousReview.getKnowledgePercent());
        int wrongBefore = evidenceFacts(previousReview.getEvidence()).wrong();
        return knowledgeNow > knowledgeBefore || facts.wrong() < wrongBefore;
    }

    /**
     * After assessment, store pending recommendations for the teacher and refresh
     * the learning-profile hypotheses. Teaching strategies always wait for the teacher.
     *
     * <p>The support level waits for the teacher too, unless
     * {@code adaptive.review.auto-apply-support-level} is on: then the AI confirms its
     * guarded decision as a system directive right away (the guardrails of
     * {@link com.ragapi.harness.adaptive.AdaptiveReviewPolicy#decideTargetLevel} already
     * kept weak evidence at the current level). A teacher's own directive is never
     * overwritten, and a teacher decision on the review later replaces or reverts it.
     *
     * @return true when the level was applied now
     */
    private boolean applySupportLevelAutomatically(AdaptiveLearningReview review) {
        if (review.getEvaluationError() != null && !review.getEvaluationError().isBlank()) return false;
        applyStrategiesAutomatically(review);
        String suggested = normalizeLevel(review.getSuggestedSupportLevel(), "STANDARD");
        String current = normalizeLevel(review.getCurrentSupportLevel(), "STANDARD");
        if (suggested.equals(current)) return false;
        if (!settings().autoApplySupportLevel()) {
            log.info("Support level suggestion {}→{} for student {} in course {} awaits teacher approval",
                    current, suggested, review.getStudentId(), review.getCourseId());
            return false;
        }
        if (review.getClassId() == null || review.getClassId().isBlank()) return false;
        try {
            if (directiveService.hasTeacherControlledDirective(
                    review.getStudentId(), review.getCourseId(), review.getClassId())) {
                log.info("Support level suggestion {}→{} for student {} in course {} left to the teacher, "
                                + "who controls the level", current, suggested,
                        review.getStudentId(), review.getCourseId());
                return false;
            }
            directiveService.archiveAutoAppliedDirectives(
                    review.getStudentId(), review.getCourseId(), review.getClassId());
            PedagogicalDirectiveRequest directiveRequest = new PedagogicalDirectiveRequest();
            directiveRequest.setStudentId(review.getStudentId());
            directiveRequest.setCourseId(review.getCourseId());
            directiveRequest.setClassId(review.getClassId());
            directiveRequest.setTopic(String.join(", ", safeList(review.getKnowledgeGaps())));
            directiveRequest.setInstruction(autoAppliedInstruction(review, suggested));
            directiveRequest.setSupportLevel(suggested);
            directiveRequest.setPriority(85);
            PedagogicalDirective draft = directiveService.createDraft(
                    directiveRequest, PedagogicalDirectiveService.AI_ACTOR_ID, "AI Tutor (tự động)");
            PedagogicalDirective confirmed = directiveService.confirm(
                    draft.getId(), PedagogicalDirectiveService.AI_ACTOR_ID);
            review.setAppliedDirectiveId(confirmed.getId());
            review.setUpdatedAt(LocalDateTime.now());
            reviewRepository.save(review);
            log.info("AI auto-applied support level {}→{} for student {} in course {} (directive {})",
                    current, suggested, review.getStudentId(), review.getCourseId(), confirmed.getId());
            publishSupportLevelChanged(review, suggested);
            return true;
        } catch (Exception error) {
            log.warn("Could not auto-apply support level for review {}: {}", review.getId(), error.getMessage());
            return false;
        }
    }

    /**
     * Creates AI_PENDING behaviors for teacher review and merges soft profile signals.
     * Pending behaviors are not retrieved into tutor prompts until APPROVED.
     */
    private void applyStrategiesAutomatically(AdaptiveLearningReview review) {
        try {
            profileService.mergeFromReview(review);
        } catch (Exception error) {
            log.warn("Could not update teaching profile from review {}: {}", review.getId(), error.getMessage());
        }
        try {
            behaviorService.createPendingFromReview(review);
        } catch (Exception error) {
            log.warn("Could not store pending teaching strategies for review {}: {}", review.getId(), error.getMessage());
        }
    }

    private void applyParsedRecommendations(AdaptiveLearningReview review, Map<String, Object> assessment) {
        List<TeachingStrategyRecommendation> structured =
                TeachingStrategyRecommendationParser.parse(assessment.get("strategyRecommendations"));
        if (structured.isEmpty()) {
            structured = TeachingStrategyRecommendationParser.fromLegacyTexts(
                    strings(assessment.get("teachingRecommendations")));
        }
        review.setStrategyRecommendations(structured);
        List<String> legacy = TeachingStrategyRecommendationParser.legacyDisplayTexts(structured);
        if (legacy.isEmpty()) {
            legacy = strings(assessment.get("teachingRecommendations"));
        }
        review.setTeachingRecommendations(legacy);
    }

    /** Pushes the new effective support level to the student's open pages. */
    private void publishSupportLevelChanged(AdaptiveLearningReview review, String effectiveLevel) {
        if (review.getStudentId() == null || review.getStudentId().isBlank()) return;
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("studentId", review.getStudentId());
            data.put("courseId", review.getCourseId() == null ? "" : review.getCourseId());
            data.put("classId", review.getClassId() == null ? "" : review.getClassId());
            data.put("supportLevel", effectiveLevel);
            data.put("previousLevel", review.getCurrentSupportLevel() == null
                    ? "" : review.getCurrentSupportLevel());
            data.put("reviewId", review.getId());
            realtimeEvents.publishToUser(review.getStudentId(), "SUPPORT_LEVEL_CHANGED",
                    "PEDAGOGICAL_DIRECTIVE",
                    review.getAppliedDirectiveId() == null ? review.getId() : review.getAppliedDirectiveId(),
                    effectiveLevel, data);
        } catch (Exception error) {
            log.warn("Could not publish SUPPORT_LEVEL_CHANGED for review {}: {}",
                    review.getId(), error.getMessage());
        }
    }

    /** Archives the AI auto-applied directive once a teacher decides on the review. */
    private void archiveAutoAppliedDirective(AdaptiveLearningReview review) {
        if (review.getAppliedDirectiveId() == null || review.getAppliedDirectiveId().isBlank()) return;
        try {
            directiveService.archiveIfPresent(review.getAppliedDirectiveId());
        } catch (Exception error) {
            log.warn("Could not archive auto-applied directive {}: {}",
                    review.getAppliedDirectiveId(), error.getMessage());
        }
    }

    /**
     * Tells the class teacher about the review. A support-level change (applied, or
     * waiting for approval) also lands in the teacher's notification inbox; the same
     * realtime event then carries the inbox fields, so open review cards refresh and
     * the bell shows it at once.
     */
    private void publishReviewCreated(AdaptiveLearningReview review, boolean applied, EvidenceFacts facts) {
        if (review.getClassId() == null || review.getClassId().isBlank()) return;
        String teacherId = classSectionRepository.findByCourseIdAndClassId(review.getCourseId(), review.getClassId())
                .map(section -> section.getTeacherId())
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .orElse(null);
        if (teacherId == null) return;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reviewId", review.getId());
        data.put("courseId", review.getCourseId());
        data.put("classId", review.getClassId());
        data.put("studentId", review.getStudentId());
        data.put("overallPercent", review.getOverallPercent());
        data.put("status", review.getStatus());
        data.put("currentSupportLevel", normalizeLevel(review.getCurrentSupportLevel(), "STANDARD"));
        data.put("suggestedSupportLevel", normalizeLevel(review.getSuggestedSupportLevel(), "STANDARD"));
        data.put("supportLevelApplied", applied);
        var notification = recordSupportLevelNotification(review, teacherId, applied, facts);
        if (notification != null) {
            notifications.publishStored(notification, "ADAPTIVE_LEARNING_REVIEW_CREATED",
                    "ADAPTIVE_LEARNING_REVIEW", review.getId(), review.getStatus(), data);
            return;
        }
        realtimeEvents.publishToUser(teacherId, "ADAPTIVE_LEARNING_REVIEW_CREATED",
                "ADAPTIVE_LEARNING_REVIEW", review.getId(), review.getStatus(), data);
    }

    /** Inbox entry for a level change only: an unchanged level is not worth a notification. */
    private com.ragapi.entity.UserNotification recordSupportLevelNotification(
            AdaptiveLearningReview review, String teacherId, boolean applied, EvidenceFacts facts) {
        if (notifications == null) return null;
        String from = normalizeLevel(review.getCurrentSupportLevel(), "STANDARD");
        String to = normalizeLevel(review.getSuggestedSupportLevel(), "STANDARD");
        if (from.equals(to)) return null;
        try {
            attachStudentIdentity(review);
            return notifications.recordSupportLevelReview(new UserNotificationService.SupportLevelNotice(
                    teacherId,
                    review.getId(),
                    review.getStudentId(),
                    studentLabel(review),
                    review.getCourseId(),
                    review.getClassId(),
                    from,
                    to,
                    applied,
                    supportLevelReason(review, facts)));
        } catch (Exception error) {
            log.warn("Could not store the support-level notification for review {}: {}",
                    review.getId(), error.getMessage());
            return null;
        }
    }

    private static String studentLabel(AdaptiveLearningReview review) {
        String name = review.getStudentName() == null ? "" : review.getStudentName().trim();
        String code = review.getStudentCode() == null ? "" : review.getStudentCode().trim();
        if (!name.isEmpty() && !code.isEmpty() && !name.equalsIgnoreCase(code)) return name + " (" + code + ")";
        if (!name.isEmpty()) return name;
        return code;
    }

    /** One short evidence sentence a teacher can verify, from graded quiz answers only. */
    static String supportLevelReason(AdaptiveLearningReview review, EvidenceFacts facts) {
        int graded = facts == null ? 0 : facts.graded();
        int correct = facts == null ? 0 : facts.correct();
        String trigger = review.getTriggerType() == null ? "" : review.getTriggerType();
        String quiz = graded > 0 ? "đúng " + correct + "/" + graded + " câu kiểm tra" : "";
        if (TRIGGER_EARLY_REPEATED_MISTAKES.equals(trigger)) {
            return graded > 0 ? "Sai liên tiếp, " + quiz + " gần nhất" : "Sai lặp lại trong các câu kiểm tra gần nhất";
        }
        if (TRIGGER_EARLY_CONSISTENT_SUCCESS.equals(trigger)) {
            return graded > 0 ? "Làm tốt liên tục, " + quiz + " gần nhất" : "Làm đúng liên tục các câu gần nhất";
        }
        String cycle = "Sau " + (review.getQuestionCount() == null ? CYCLE_SIZE : review.getQuestionCount())
                + " câu hỏi trong môn";
        return graded > 0 ? cycle + ", " + quiz : cycle;
    }

    public Optional<String> adaptiveSupportLevel(String studentId, String courseId, String classId) {
        return reviewRepository.findByStudentIdAndCourseIdAndClassIdOrderByCreatedAtDesc(studentId, courseId, classId)
                .stream()
                .filter(review -> review.getEvaluationError() == null || review.getEvaluationError().isBlank())
                .filter(review -> review.getConfidencePercent() != null && review.getConfidencePercent() >= 75)
                .filter(review -> Set.of("PENDING", "APPROVED").contains(
                        review.getStatus() == null ? "" : review.getStatus().toUpperCase(Locale.ROOT)))
                .map(review -> normalizeLevel(review.getSuggestedSupportLevel(), "STANDARD"))
                .findFirst();
    }

    public List<AdaptiveLearningReview> listForTeacher(String courseId, String classId) {
        String safeCourse = requireText(courseId, "courseId");
        String safeClass = requireText(classId, "classId");
        List<AdaptiveLearningReview> reviews = reviewRepository.findByCourseIdAndClassIdOrderByCreatedAtDesc(safeCourse, safeClass);
        reviews.forEach(this::attachStudentIdentity);
        return reviews;
    }

    public List<AdaptiveStudentLabelOverview> listStudentLabels(String courseId, String classId) {
        return classOverview().listStudentLabels(courseId, classId);
    }

    public StudentCourseLearningSummary summarizeStudentCourse(String studentId, String courseId, String classId) {
        return classOverview().summarizeStudentCourse(studentId, courseId, classId);
    }

    private AdaptiveClassOverview classOverview() {
        return new AdaptiveClassOverview(
                reviewRepository,
                enrollmentRepository,
                classRosterService,
                conversationRepository,
                messageRepository,
                chatService,
                objectMapper,
                directiveService);
    }

    public AdaptiveLearningReview get(String reviewId) {
        AdaptiveLearningReview review = reviewRepository.findById(requireText(reviewId, "reviewId"))
                .orElseThrow(() -> new IllegalArgumentException("Adaptive learning review not found"));
        attachStudentIdentity(review);
        return review;
    }

    public AdaptiveLearningReview decide(
            String reviewId, String teacherId, AdaptiveLearningReviewDecisionRequest request) {
        return decide(reviewId, teacherId, "TEACHER", request);
    }

    public AdaptiveLearningReview decide(
            String reviewId, String teacherId, String teacherRole, AdaptiveLearningReviewDecisionRequest request) {
        if (request == null) throw new IllegalArgumentException("Request body is required");
        AdaptiveLearningReview review = get(reviewId);
        if (!"PENDING".equalsIgnoreCase(review.getStatus())) {
            throw new IllegalStateException("This review has already been processed");
        }
        String decision = requireText(request.getDecision(), "decision").toUpperCase(Locale.ROOT);
        if (!DECISIONS.contains(decision)) throw new IllegalArgumentException("Unsupported decision");
        String feedback = request.getTeacherFeedback() == null ? "" : request.getTeacherFeedback().trim();
        if (feedback.length() > 5000) throw new IllegalArgumentException("Teacher feedback exceeds 5000 characters");

        review.setTeacherId(requireText(teacherId, "teacherId"));
        review.setTeacherFeedback(feedback);
        review.setTeacherDecision(decision);
        review.setReviewedAt(LocalDateTime.now());
        review.setUpdatedAt(LocalDateTime.now());

        if ("REJECT".equals(decision)) {
            // Rejecting reverts everything the AI applied: the level and its strategies,
            // so the student falls back to the default way of teaching.
            archiveAutoAppliedDirective(review);
            behaviorService.rejectReviewBehaviors(review.getId());
            review.setTeacherSelectedStrategies(List.of());
            review.setStatus("REJECTED");
            AdaptiveLearningReview rejected = reviewRepository.save(review);
            publishSupportLevelChanged(rejected, directiveService.resolveSupportLevel(
                    rejected.getStudentId(), rejected.getCourseId(), rejected.getClassId()));
            return rejected;
        }
        StrategyChoice choice = validateStrategyChoice(review, request);
        // A teacher decision replaces the AI auto-applied directive.
        archiveAutoAppliedDirective(review);

        String selectedLevel = "MODIFY".equals(decision)
                ? normalizeLevel(request.getSupportLevel(), review.getSuggestedSupportLevel())
                : review.getSuggestedSupportLevel();
        String instruction = teacherInstruction(review, feedback);
        PedagogicalDirectiveRequest directiveRequest = new PedagogicalDirectiveRequest();
        directiveRequest.setStudentId(review.getStudentId());
        directiveRequest.setCourseId(review.getCourseId());
        directiveRequest.setClassId(review.getClassId());
        directiveRequest.setTopic(String.join(", ", safeList(review.getKnowledgeGaps())));
        directiveRequest.setInstruction(instruction);
        directiveRequest.setSupportLevel(selectedLevel);
        directiveRequest.setPriority(85);
        PedagogicalDirective draft = directiveService.createDraft(directiveRequest, teacherId, teacherId);
        PedagogicalDirective confirmed = directiveService.confirm(draft.getId(), teacherId);
        review.setAppliedDirectiveId(confirmed.getId());
        review.setSuggestedSupportLevel(selectedLevel);
        review.setTeacherSelectedStrategies(choice.selected());
        review.setTeacherCustomStrategy(choice.custom());
        review.setStatus("APPROVED");
        AdaptiveLearningReview approved = reviewRepository.save(review);
        applyTeacherStrategies(approved, choice, new BehaviorActor(teacherId, teacherId, teacherRole));
        publishSupportLevelChanged(approved, selectedLevel);
        return approved;
    }

    private record StrategyChoice(List<String> selected, String custom, String shareScope, String shareDomain) {}

    /** Validates the checkbox choice before anything is changed. Accepts strategy codes or legacy texts. */
    private StrategyChoice validateStrategyChoice(
            AdaptiveLearningReview review, AdaptiveLearningReviewDecisionRequest request) {
        List<String> recommendations = safeList(review.getTeachingRecommendations());
        Set<String> allowed = new HashSet<>();
        recommendations.forEach(item -> allowed.add(item.trim()));
        if (review.getStrategyRecommendations() != null) {
            for (TeachingStrategyRecommendation item : review.getStrategyRecommendations()) {
                if (item.getStrategyCode() != null) allowed.add(item.getStrategyCode());
                String display = TeachingStrategyRecommendationParser.legacyDisplayTexts(List.of(item))
                        .stream().findFirst().orElse(null);
                if (display != null) allowed.add(display);
            }
        }
        List<String> selected;
        if (request.getSelectedStrategies() == null) {
            selected = review.getStrategyRecommendations() != null && !review.getStrategyRecommendations().isEmpty()
                    ? review.getStrategyRecommendations().stream()
                    .map(TeachingStrategyRecommendation::getStrategyCode)
                    .filter(Objects::nonNull)
                    .toList()
                    : new ArrayList<>(recommendations);
        } else {
            selected = new ArrayList<>();
            for (String item : request.getSelectedStrategies()) {
                String text = item == null ? "" : item.trim();
                if (text.isEmpty() || selected.contains(text)) continue;
                if (!allowed.contains(text)) {
                    throw new IllegalArgumentException("Chiến lược được chọn không thuộc đề xuất của AI");
                }
                selected.add(text);
            }
        }
        String custom = trimToNull(request.getCustomStrategy());
        if (custom != null && custom.length() > TeachingBehaviorService.MAX_INSTRUCTION_LENGTH) {
            throw new IllegalArgumentException("Chiến lược khác tối đa "
                    + TeachingBehaviorService.MAX_INSTRUCTION_LENGTH + " ký tự");
        }
        String shareScope = trimToNull(request.getShareScope());
        String shareDomain = null;
        if (shareScope != null) {
            shareScope = shareScope.toUpperCase(Locale.ROOT);
            if (!Set.of("COURSE", "DOMAIN", "GLOBAL").contains(shareScope)) {
                throw new IllegalArgumentException("Phạm vi chia sẻ không hợp lệ");
            }
            if ("DOMAIN".equals(shareScope)) shareDomain = TeachingBehaviorService.requireDomain(request.getShareDomain());
        }
        return new StrategyChoice(List.copyOf(selected), custom, shareScope, shareDomain);
    }

    /** Checked strategies (+ "Khác") become the student's approved behaviors; optionally shared wider. */
    private void applyTeacherStrategies(AdaptiveLearningReview review, StrategyChoice choice, BehaviorActor actor) {
        try {
            List<TeachingBehavior> approved = behaviorService.approveReviewBehaviors(
                    review, choice.selected(), choice.custom(), actor);
            if (choice.shareScope() != null && !approved.isEmpty()) {
                List<String> names = new ArrayList<>();
                if (review.getStudentName() != null) names.add(review.getStudentName());
                if (review.getStudentCode() != null) names.add(review.getStudentCode());
                behaviorService.shareBehaviors(approved, choice.shareScope(), choice.shareDomain(),
                        review.getCourseId(), names, actor);
            }
        } catch (Exception error) {
            log.warn("Could not store teacher-selected strategies for review {}: {}",
                    review.getId(), error.getMessage());
        }
    }

    private void attachStudentIdentity(AdaptiveLearningReview review) {
        if (review == null || review.getStudentId() == null) return;
        var identity = classRosterService.resolveStudent(
                review.getStudentId(), review.getCourseId(), review.getClassId());
        if (identity == null) return;
        review.setStudentName(identity.getStudentName());
        review.setStudentCode(identity.getStudentCode());
        review.setStudentEmail(identity.getStudentEmail());
    }
}
