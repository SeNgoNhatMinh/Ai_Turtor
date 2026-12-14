package com.ragapi.harness.routing;

import com.ragapi.harness.memory.LearningMemoryText;
import static com.ragapi.util.ValidationUtils.STUDENT_QUESTION_MAX_LENGTH;
import static com.ragapi.util.ValidationUtils.optionalCodeSnippet;
import static com.ragapi.util.ValidationUtils.requireMaxLength;
import static com.ragapi.util.ValidationUtils.requireText;

import com.ragapi.dto.AiQueryRequest;
import com.ragapi.dto.AiQueryResponse;
import com.ragapi.dto.CodeMentorRequest;
import com.ragapi.dto.CourseRagAnswer;
import com.ragapi.dto.HarnessLogRequest;
import com.ragapi.dto.IntentClassification;
import com.ragapi.dto.RagQueryIntent;
import com.ragapi.dto.RagSourceEvidence;
import com.ragapi.dto.SuggestionItem;
import com.ragapi.dto.TutorIntentContext;
import com.ragapi.harness.directive.PedagogicalDirectiveService;
import com.ragapi.service.student.StudentDailyQuestionQuotaService;
import com.ragapi.harness.answer.generation.SupportLevelPrompt;
import com.ragapi.harness.behavior.plan.StudentLearningContext;
import com.ragapi.harness.behavior.plan.TeachingPlan;
import com.ragapi.harness.entity.QuestionEscalation;
import com.ragapi.harness.entity.TutorSession;
import com.ragapi.harness.learning.LearningPathGroundingService;
import com.ragapi.harness.util.ChapterHeadingUtils;
import com.ragapi.harness.util.HarnessRouting;
import com.ragapi.harness.util.LearningPathParser;
import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.util.StudentChatIntentDetector;
import com.ragapi.harness.util.HarnessRoutePolicy;
import com.ragapi.harness.scope.CourseScopeGateService;
import com.ragapi.harness.util.StudentFacingMessages;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** One student turn: choose the route, write the answer, then save it. */
@Slf4j
class TutorQueryTurn {

    static boolean embedsTeachingBehavior(
            boolean refuseWorker,
            boolean learningPathOnly,
            boolean guidedLesson,
            boolean chapterInMemory
    ) {
        return !refuseWorker && !learningPathOnly && !guidedLesson && !chapterInMemory;
    }


    final TutorQueryService queries;
    boolean quotaCharged;
    String generationTraceId = "";

    TutorQueryTurn(TutorQueryService queries) {
        this.queries = queries;
    }

    ResponseEntity<?> run(
            AiQueryRequest request,
            String userId,
            String userName,
            String userEmail,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) throws IOException {
            if (request == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "request body is required"));
            }
            TurnState state = new TurnState();
            state.userId = userId;
            ResponseEntity<?> routed = prepareQuestion(
                    state, request, userName, userEmail, authentication, httpRequest);
            if (routed != null) {
                return routed;
            }
            chooseAnswer(state, request);
            return saveTurn(state, request, userName, userEmail);
    }

    void applyGroundedLearningPath(
            CourseRagAnswer ragAnswer,
            List<SuggestionItem> lessons,
            String supportLevel
    ) {
        if (lessons == null || lessons.isEmpty()) {
            ragAnswer.setAnswer(StudentFacingMessages.noMatchingStudyUnit());
            ragAnswer.setSources(List.of());
            ragAnswer.setSourceEvidence(List.of());
            ragAnswer.setGroundingType("NONE");
            return;
        }
        ragAnswer.setAnswer(queries.learningPathGroundingService.pathAnswer(lessons, supportLevel));
        Set<String> materialIds = new LinkedHashSet<>();
        for (SuggestionItem lesson : lessons) {
            if (lesson.getSourceMaterialIds() != null) {
                materialIds.addAll(lesson.getSourceMaterialIds());
            }
        }
        List<RagSourceEvidence> evidence = queries.learningPathGroundingService.citedEvidence(
                        lessons,
                        ragAnswer.getSourceEvidence()
                ).stream()
                .filter(item -> item.getMaterialId() != null && materialIds.contains(item.getMaterialId()))
                .map(TutorQueryTurn::withoutInternalKnowledgeLabel)
                .toList();
        ragAnswer.setSourceEvidence(evidence);
        if (evidence.isEmpty()) {
            ragAnswer.setSources(lessons.stream()
                    .map(SuggestionItem::getChapterTitle)
                    .filter(title -> title != null && !title.isBlank())
                    .map(ChapterHeadingUtils::studentFacingTitle)
                    .distinct()
                    .toList());
            return;
        }
        ragAnswer.setSources(evidence.stream()
                .map(item -> {
                    String title = item.getMaterialTitle() == null || item.getMaterialTitle().isBlank()
                            ? item.getChapter()
                            : item.getMaterialTitle();
                    return ChapterHeadingUtils.studentFacingTitle(title);
                })
                .filter(title -> title != null && !title.isBlank())
                .distinct()
                .toList());
    }

    static RagSourceEvidence withoutInternalKnowledgeLabel(RagSourceEvidence item) {
        item.setMaterialTitle(ChapterHeadingUtils.studentFacingTitle(item.getMaterialTitle()));
        item.setChapter(ChapterHeadingUtils.studentFacingTitle(item.getChapter()));
        return item;
    }

    void applyDailyQuota(AiQueryResponse response, String studentId, String courseId) {
        if (studentId == null || studentId.isBlank() || courseId == null || courseId.isBlank()) {
            return;
        }
        try {
            StudentDailyQuestionQuotaService.QuotaUsage usage = queries.questionQuotaService.currentUsage(studentId, courseId);
            response.setDailyQuestionUsed(usage.used());
            response.setDailyQuestionLimit(queries.questionQuotaService.dailyLimit());
            response.setDailyQuestionRemaining(usage.remaining());
        } catch (RuntimeException ignored) {
            // Quota readout must not fail the student answer.
        }
    }

    void applyIntentMetadata(AiQueryResponse response, IntentClassification intent) {
        if (response == null || intent == null) {
            return;
        }
        response.setSubIntent(intent.getSubIntent());
        response.setDomain(intent.getDomain());
        response.setAnswerPolicy(intent.getAnswerPolicy());
        response.setRequiresCourseMaterial(intent.getRequiresCourseMaterial());
        response.setRoutingStrategy(intent.getRoutingStrategy());
    }

    void logRouteDecision(
            String courseId,
            String conversationId,
            String studentId,
            IntentClassification intent,
            String worker,
            long startedNanos
    ) {
        try {
            long latencyMs = Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
            HarnessLogRequest logRequest = new HarnessLogRequest();
            logRequest.setTraceId(currentTraceId());
            logRequest.setConversationId(conversationId);
            logRequest.setStudentId(studentId);
            logRequest.setCourseId(courseId);
            logRequest.setWorkflowName("Student Chat Harness");
            logRequest.setNodeName("Harness Router");
            logRequest.setMode(worker);
            logRequest.setEventType("ROUTE_DECIDED");
            logRequest.setStatus("SUCCESS");
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("worker", worker == null ? "" : worker);
            metadata.put("strategy", intent == null || intent.getRoutingStrategy() == null ? "" : intent.getRoutingStrategy());
            metadata.put("subIntent", intent == null || intent.getSubIntent() == null ? "" : intent.getSubIntent());
            metadata.put("latencyMs", latencyMs);
            logRequest.setMetadata(metadata);
            queries.harnessLogService.createLog(logRequest);
        } catch (RuntimeException error) {
            log.warn("Harness route log skipped: {}", error.getMessage());
        }
    }

    /** The trace id this turn's answer is recorded under, so the route log joins the same trace. */
    String currentTraceId() {
        if (generationTraceId != null && !generationTraceId.isBlank()) {
            return generationTraceId;
        }
        var attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            String traceId = com.ragapi.config.RagTraceFilter.traceIdOf(servletAttributes.getRequest());
            if (traceId != null) {
                return traceId;
            }
        }
        return UUID.randomUUID().toString();
    }

    String appendTutorContext(String base, String extra) {
        if (extra == null || extra.isBlank()) {
            return base == null ? "" : base;
        }
        if (base == null || base.isBlank()) {
            return extra;
        }
        return base + "\n" + extra;
    }

    String learningPathSupportContext(String supportLevel) {
        String normalized = supportLevel == null ? "STANDARD" : supportLevel.trim().toUpperCase(Locale.ROOT);
        int count = LearningPathGroundingService.lessonCountForSupportLevel(normalized);
        return switch (normalized) {
            case "HIGH_SUPPORT" -> """
                    - Learning path for HIGH_SUPPORT: use at most %d real chapter titles from COURSE MATERIAL CONTEXT, in textbook order.
                      Split the topic into small steps. Do not invent a chapter that is not in the material.
                    """.formatted(count).stripTrailing();
            case "CHALLENGE" -> """
                    - Learning path for CHALLENGE: use at most %d real chapter titles that best match the question.
                      Do not add easier filler chapters. Do not invent a chapter that is not in the material.
                    """.formatted(count).stripTrailing();
            default -> """
                    - Learning path for STANDARD: use at most %d real chapter titles from the course material, in textbook order.
                      Do not invent a chapter that is not in the material.
                    """.formatted(count).stripTrailing();
        };
    }

    String supportLevelTutorContext(String supportLevel) {
        return SupportLevelPrompt.from(supportLevel).activeLevelReminder();
    }

    String improvePlanContextBlock(RagQueryIntent intent) {
        return """
                - Improve Plan review context:
                  learningObjective: %s
                  retrievalTerms: %s
                  sourceTerms: %s
                  sourceMaterialCount: %d
                  sourceChunkCount: %d
                  Use the source terms and linked chunks as the factual anchor. Do not search using tutoring meta-language.
                """.formatted(
                intent.getLearningObjective() == null ? "" : intent.getLearningObjective(),
                intent.getRetrievalTerms() == null ? List.of() : intent.getRetrievalTerms(),
                intent.getSourceTerms() == null ? List.of() : intent.getSourceTerms(),
                intent.getSourceMaterialIds() == null ? 0 : intent.getSourceMaterialIds().size(),
                intent.getSourceChunkIds() == null ? 0 : intent.getSourceChunkIds().size()
        ).stripTrailing();
    }

    IntentClassification buildHarnessIntent(AiQueryRequest request, String mode) {
        String subIntent = normalizedHarnessValue(request.getHarnessSubIntent());
        if (subIntent == null) {
            subIntent = switch (mode) {
                case IntentClassifierService.MODE_CODE -> "TECHNICAL_MENTORING";
                case IntentClassifierService.MODE_ESCALATE -> "TEACHER_POLICY";
                case IntentClassifierService.MODE_REFUSE -> "OFF_TOPIC";
                case IntentClassifierService.MODE_CURRICULUM -> IntentClassifierService.MODE_CURRICULUM;
                default -> "EXPLAIN_CONCEPT";
            };
        }
        String domain = normalizedHarnessValue(request.getHarnessDomain());
        if (domain == null) {
            domain = "GENERAL_STUDY";
        }
        double confidence = request.getHarnessConfidence() == null
                ? 0.99
                : Math.max(0.0, Math.min(0.99, request.getHarnessConfidence()));
        boolean requiresCourseMaterial = IntentClassifierService.MODE_RAG.equals(mode)
                && !"CONVERSATIONAL".equals(subIntent)
                && !"OFF_TOPIC".equals(subIntent)
                && !IntentClassifierService.MODE_CURRICULUM.equals(subIntent);
        String answerPolicy = switch (mode) {
            case IntentClassifierService.MODE_CODE ->
                    "Guide, explain, review, or debug without completing assessed work.";
            case IntentClassifierService.MODE_ESCALATE ->
                    "Create escalation. Do not answer teacher-only decisions.";
            case IntentClassifierService.MODE_REFUSE ->
                    "Refuse non-academic chat. Ask for a course question instead.";
            case IntentClassifierService.MODE_CURRICULUM ->
                    "Greet the student and show the official course curriculum, not book headings.";
            default -> requiresCourseMaterial
                    ? "Answer from course materials and approved knowledge; escalate when evidence is insufficient."
                    : "Respond naturally as a course tutor without inventing course facts.";
        };
        String reason = request.getHarnessReason() == null || request.getHarnessReason().isBlank()
                ? "n8n AI Harness selected the backend route"
                : request.getHarnessReason().trim();
        String strategy = normalizedHarnessValue(request.getHarnessRoutingStrategy());
        return IntentClassification.builder()
                .mode(mode)
                .reason(reason)
                .confidence(confidence)
                .subIntent(subIntent)
                .domain(domain)
                .answerPolicy(answerPolicy)
                .requiresCourseMaterial(requiresCourseMaterial)
                .routingStrategy(strategy == null ? "N8N_HARNESS" : strategy)
                .build();
    }

    String normalizedHarnessValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase();
        return normalized.matches("[A-Z][A-Z0-9_]{0,63}") ? normalized : null;
    }

    ResponseEntity<?> handleCodeMentorIntent(
            AiQueryRequest request,
            String question,
            String courseId,
            String classId,
            String userId,
            IntentClassification intent
    ) {
        CodeMentorRequest codeRequest = new CodeMentorRequest();
        codeRequest.setStudentId(userId);
        codeRequest.setCourseId(courseId);
        codeRequest.setClassId(classId);
        codeRequest.setQuestion(question);
        codeRequest.setCode(request.getCodeSnippet());
        codeRequest.setConversationId(request.getConversationId());

        queries.generationGate.checkpoint();
        var codeResponse = queries.codeMentorService.mentor(codeRequest);
        queries.generationGate.checkpoint();

        AiQueryResponse response = new AiQueryResponse();
        response.setMode(IntentClassifierService.MODE_CODE);
        response.setIntentReason(intent.getReason());
        response.setIntentConfidence(intent.getConfidence());
        applyIntentMetadata(response, intent);
        response.setAnswer(codeResponse.getAnswer());
        response.setOutcome(StudentFacingMessages.isUnavailableMessage(codeResponse.getAnswer())
                ? "AI_UNAVAILABLE" : "ANSWERED");
        response.setConfidence(intent.getConfidence());
        response.setEscalated(false);
        response.setConversationId(codeResponse.getConversationId());
        response.setUserMessageId(codeResponse.getUserMessageId());
        response.setAssistantMessageId(codeResponse.getAssistantMessageId());
        response.setSources(List.of("CODE"));
        response.setSourceEvidence(List.of());
        response.setGroundingType(codeResponse.getGroundingType());
        response.setCourseId(courseId);
        response.setSupportLevel(codeResponse.getSupportLevel());
        response.setTeachingStrategy(codeResponse.getTeachingStrategy());
        response.setTeachingStrategyName(codeResponse.getTeachingStrategyName());
        response.setTeachingStrategyReason(codeResponse.getTeachingStrategyReason());
        response.setTeachingStrategyExploring(codeResponse.getTeachingStrategyExploring());
        attachTutorSessionContext(
                response,
                request,
                codeResponse.getConversationId(),
                codeResponse.getUserMessageId(),
                codeResponse.getAssistantMessageId()
        );
        return ResponseEntity.ok(response);
    }

    ResponseEntity<?> handleEscalationIntent(
            AiQueryRequest request,
            String question,
            String courseId,
            String classId,
            String userId,
            String userName,
            String userEmail,
            IntentClassification intent
    ) {
        QuestionEscalation questionEscalation = null;
        if (userId != null && !userId.isBlank() && LearningMemoryText.canAutoEscalate(question)) {
            questionEscalation = queries.mentorEscalationService.createQuestionEscalation(
                    userId,
                    userEmail != null ? userEmail : "user@example.com",
                    userName != null ? userName : userId,
                    question,
                    "Intent classifier routed this question directly to teacher escalation.",
                    courseId,
                    classId
            );
        }

        AiQueryResponse response = new AiQueryResponse();
        response.setMode(IntentClassifierService.MODE_ESCALATE);
        response.setOutcome("NEEDS_MENTOR");
        response.setIntentReason(intent.getReason());
        response.setIntentConfidence(intent.getConfidence());
        applyIntentMetadata(response, intent);
        response.setAnswer(questionEscalation != null
                ? "Câu hỏi đã được gửi cho giáo viên/mentor phụ trách."
                : "Câu hỏi này cần giáo viên/mentor hỗ trợ. Vui lòng đăng nhập để tạo phiếu escalation.");
        response.setConfidence(intent.getConfidence());
        response.setEscalated(questionEscalation != null);
        response.setEscalationReason(intent.getReason());
        response.setQuestionEscalationId(questionEscalation != null ? questionEscalation.getId() : null);
        response.setSources(List.of());
        response.setSourceEvidence(List.of());
        response.setGroundingType("NONE");
        response.setCourseId(courseId);
        response.setSupportLevel(queries.pedagogicalDirectiveService.resolveSupportLevel(userId, courseId, classId));
        if (userId != null && !userId.isBlank()) {
            var savedExchange = queries.aiConversationService.saveExchangeWithMessages(
                    userId,
                    request.getConversationId(),
                    courseId,
                    classId,
                    question,
                    response.getAnswer(),
                    questionEscalation != null ? questionEscalation.getId() : null,
                    IntentClassifierService.MODE_ESCALATE,
                    intent.getConfidence(),
                    List.of(),
                    List.of(),
                    "NONE"
            );
            response.setConversationId(savedExchange.conversationId());
            response.setUserMessageId(savedExchange.userMessageId());
            response.setAssistantMessageId(savedExchange.assistantMessageId());
            attachTutorSessionContext(
                    response,
                    request,
                    savedExchange.conversationId(),
                    savedExchange.userMessageId(),
                    savedExchange.assistantMessageId()
            );
        }
        applyDailyQuota(response, userId, courseId);
        return ResponseEntity.ok(response);
    }

    void attachTutorSessionContext(
            AiQueryResponse response,
            AiQueryRequest request,
            String conversationId,
            String userMessageId,
            String assistantMessageId
    ) {
        String sessionId = request.getTutorSessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        String phase = request.getSessionPhase() == null ? "TEACH" : request.getSessionPhase();
        TutorSession session = null;
        if (conversationId != null && userMessageId != null && assistantMessageId != null) {
            queries.aiConversationService.attachExchangeToTutorSession(
                    conversationId, userMessageId, assistantMessageId, sessionId, phase);
            session = queries.tutorSessionService.recordStudentTurn(sessionId, conversationId);
        }
        if (session == null) {
            session = queries.tutorSessionService.getSession(sessionId);
        }
        response.setTutorSessionId(sessionId);
        response.setSessionPhase(session.getPhase() == null ? phase : session.getPhase());
        response.setSupportLevel(queries.pedagogicalDirectiveService.resolveSupportLevel(
                session.getStudentId(), request.getCourseId(), request.getClassId()));
    }

    private ResponseEntity<?> prepareQuestion(
            TurnState state,
            AiQueryRequest request,
            String userName,
            String userEmail,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
            if (request == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "request body is required"));
            }
            if (queries.isStudent(authentication)) {
                state.userId = authentication.getName();
            }
            generationTraceId = queries.resolveGenerationTraceId(request, httpRequest);
            queries.generationGate.bind(generationTraceId, state.userId);
            state.question = queries.normalizeStudentQuestion(
                    requireMaxLength(queries.resolveQuestion(request), "state.question", STUDENT_QUESTION_MAX_LENGTH)
            );
            String codeSnippet = optionalCodeSnippet(request.getCodeSnippet(), "codeSnippet");
            state.courseId = requireText(request.getCourseId(), "state.courseId");
            state.classId = queries.normalizeScopeValue(request.getClassId());
            // Support level only — teaching behaviors are resolved after final state.intent routing.
            state.tutorGuidance =
                    queries.pedagogicalDirectiveService.resolveTutorGuidance(state.userId, state.courseId, state.classId);
            state.canonicalSupportLevel = state.tutorGuidance.supportLevel();
            state.persistTurn = !Boolean.FALSE.equals(request.getPersist());
            if (queries.isStudent(authentication) && state.persistTurn && !Boolean.TRUE.equals(request.getQuotaConsumed())) {
                queries.questionQuotaService.consume(authentication.getName(), state.courseId);
                quotaCharged = true;
            }
            state.recentHistoryContext = "";
            try {
                state.recentHistoryContext = queries.aiConversationService.buildRecentTutorContext(
                        request.getConversationId(), state.userId);
            } catch (RuntimeException historyError) {
                log.warn("Tutor history unavailable; continuing without chat context: {}", historyError.getMessage());
            }
            state.sessionTopic = null;
            state.sessionPhase = request.getSessionPhase();
            state.sessionSupportLevel = state.canonicalSupportLevel;
            state.sessionSuggestedTopics = List.of();
            if (request.getTutorSessionId() != null && !request.getTutorSessionId().isBlank()) {
                try {
                    TutorSession activeSession = queries.tutorSessionService.synchronizeTeacherControlledSupport(
                            request.getTutorSessionId(), state.classId, state.canonicalSupportLevel);
                    state.sessionTopic = activeSession.getTopic();
                    if (activeSession.getPhase() != null && !activeSession.getPhase().isBlank()) {
                        state.sessionPhase = activeSession.getPhase();
                    }
                    if (activeSession.getSuggestedTopics() != null) {
                        state.sessionSuggestedTopics = activeSession.getSuggestedTopics();
                    }
                } catch (RuntimeException sessionError) {
                    log.debug("Tutor session unavailable for state.intent context: {}", sessionError.getMessage());
                }
            }
            long routeStarted = System.nanoTime();
            state.routingMode = HarnessRouting.normalizeMode(request.getHarnessMode());
            if (state.routingMode != null) {
                state.intent = buildHarnessIntent(request, state.routingMode);
            } else {
                String classifierHistory = queries.aiConversationService.buildRecentTutorContextForClassifier(
                        request.getConversationId(), state.userId);
                state.intent = queries.classifyStudentIntent(
                        state.question,
                        codeSnippet,
                        state.courseId,
                        new TutorIntentContext(classifierHistory, state.sessionPhase, state.sessionTopic)
                );
                state.routingMode = state.intent.getMode();
            }
            boolean workerLocked = IntentClassifierService.MODE_REFUSE.equals(state.routingMode)
                    || IntentClassifierService.MODE_CURRICULUM.equals(state.routingMode);
            if (!workerLocked && !state.persistTurn) {
                state.routingMode = IntentClassifierService.MODE_RAG;
            }
            if (!workerLocked && queries.isUnderstandingRemediation(state.question)) {
                state.routingMode = IntentClassifierService.MODE_RAG;
            }
            // Grading a finished guided practice quotes "Bài N: ..." from the concept line;
            // it is a review, never a request to open that lesson again.
            boolean finishedWorkReview = CourseAnswerRequestPolicyService.isFinishedWorkReview(state.question);
            state.guidedLesson = !finishedWorkReview
                    && request != null
                    && "GUIDED_LESSON".equalsIgnoreCase(request.getInteractionType());
            if (!workerLocked && state.guidedLesson) {
                state.routingMode = IntentClassifierService.MODE_RAG;
                state.intent.setMode(IntentClassifierService.MODE_RAG);
                state.intent.setSubIntent("LESSON_TEACH");
                state.intent.setRequiresCourseMaterial(true);
                state.intent.setRoutingStrategy("GUIDED_LESSON");
            }
            state.improvePlanIntent = queries.improvePlanService.resolveReviewIntent(
                    state.userId,
                    state.courseId,
                    request.getImprovePlanId(),
                    request.getPlanItemId()
            );
            RagQueryIntent remediationIntent = queries.buildUnderstandingRemediationIntent(request, state.userId, state.question);
            RagQueryIntent sourceBackedIntent = remediationIntent != null
                    ? remediationIntent
                    : queries.buildSourceBackedIntent(request, state.question);
            state.provenanceIntent = state.improvePlanIntent != null ? state.improvePlanIntent : sourceBackedIntent;
            if (!workerLocked && state.provenanceIntent != null) {
                state.routingMode = IntentClassifierService.MODE_RAG;
                state.intent.setMode(IntentClassifierService.MODE_RAG);
                state.intent.setSubIntent(state.guidedLesson ? "LESSON_TEACH" : "EXPLAIN_CONCEPT");
                state.intent.setRequiresCourseMaterial(true);
                state.intent.setRoutingStrategy(state.improvePlanIntent != null
                        ? "IMPROVE_PLAN_PROVENANCE"
                        : (state.guidedLesson ? "GUIDED_LESSON_PROVENANCE" : "SOURCE_BACKED_STUDY_TIP"));
                if (state.improvePlanIntent != null
                        && state.improvePlanIntent.getLearningObjective() != null
                        && !state.improvePlanIntent.getLearningObjective().isBlank()) {
                    state.question = "Ôn tập theo Improve Plan: " + state.improvePlanIntent.getLearningObjective();
                }
            }
            if (!workerLocked && !finishedWorkReview && StudentChatIntentDetector.isLessonStart(state.question)) {
                state.routingMode = IntentClassifierService.MODE_RAG;
                state.intent.setMode(IntentClassifierService.MODE_RAG);
                state.intent.setSubIntent("LESSON_TEACH");
                state.intent.setRequiresCourseMaterial(true);
                if (!"GUIDED_LESSON".equals(state.intent.getRoutingStrategy())
                        && !"GUIDED_LESSON_PROVENANCE".equals(state.intent.getRoutingStrategy())) {
                    state.intent.setRoutingStrategy("GUIDED_LESSON");
                }
            }
            applyCourseScope(state, finishedWorkReview, request);
            log.info("Tutor routing decision: worker={}, harnessMode={}, subIntent={}, strategy={}, confidence={}, improvePlanId={}, planItemId={}",
                    state.routingMode, request.getHarnessMode(), state.intent.getSubIntent(),
                    state.intent.getRoutingStrategy(), state.intent.getConfidence(),
                    state.improvePlanIntent == null ? null : state.improvePlanIntent.getImprovePlanId(),
                    state.improvePlanIntent == null ? null : state.improvePlanIntent.getPlanItemId());
            logRouteDecision(state.courseId, request.getConversationId(), state.userId, state.intent, state.routingMode, routeStarted);

            if (IntentClassifierService.MODE_CODE.equals(state.routingMode)) {
                return handleCodeMentorIntent(request, state.question, state.courseId, state.classId, state.userId, state.intent);
            }

            if (IntentClassifierService.MODE_ESCALATE.equals(state.routingMode)) {
                return handleEscalationIntent(
                        request, state.question, state.courseId, state.classId, state.userId, userName, userEmail, state.intent);
            }

        return null;
    }

    /**
     * Context layer: the LLM reads the admin-written course context and decides
     * by meaning whether a student question belongs to this course. Off-course
     * questions are refused here, before retrieval and before any mentor ticket;
     * course questions keep their course reading for retrieval and the answer.
     * Lesson flows, quiz grading and app-sent prompts are already course-bound.
     */
    private void applyCourseScope(TurnState state, boolean finishedWorkReview, AiQueryRequest request) {
        // An explicitly selected Code Mentor session has its own support contract.
        boolean explicitCodeMode = request != null
                && "CODE".equalsIgnoreCase(request.getRequestedMode());
        boolean freeTextRoute = IntentClassifierService.MODE_RAG.equals(state.routingMode)
                || IntentClassifierService.MODE_REFUSE.equals(state.routingMode)
                || IntentClassifierService.MODE_CURRICULUM.equals(state.routingMode)
                || (IntentClassifierService.MODE_CODE.equals(state.routingMode) && !explicitCodeMode);
        boolean preserveAuthorizedRoute = state.guidedLesson
                || StudentChatIntentDetector.isLessonStart(state.question)
                || StudentChatIntentDetector.isLessonDeepPath(state.question)
                || StudentChatIntentDetector.isLessonDeepTeach(state.question)
                || IntentClassifierService.MODE_CODE.equals(state.routingMode);
        if (queries.courseScopeGate == null
                || !freeTextRoute
                || state.intent == null
                || state.provenanceIntent != null
                || finishedWorkReview
                || queries.isUnderstandingRemediation(state.question)
                || com.ragapi.harness.memory.LearningMemoryText.isAppGeneratedPrompt(state.question)) {
            return;
        }
        CourseScopeGateService.ScopeDecision decision;
        try {
            decision = queries.courseScopeGate.assess(state.courseId, state.question, state.recentHistoryContext);
        } catch (RuntimeException error) {
            log.warn("Course scope gate failed: {}", error.getMessage());
            decision = CourseScopeGateService.ScopeDecision.unknown("Course scope gate failed");
        }
        if (decision.verdict() == CourseScopeGateService.Verdict.UNKNOWN) {
            if ("Scope gate skipped".equals(decision.reason())) return;
            HarnessRoutePolicy.forceRefuse(state.intent);
            state.intent.setRoutingStrategy("COURSE_SCOPE_GATE_UNAVAILABLE");
            state.intent.setReason(decision.reason());
            state.routingMode = IntentClassifierService.MODE_REFUSE;
            state.scopeReply = "Mình chưa kiểm tra được phạm vi môn học lúc này. Bạn thử lại sau nhé.";
            return;
        }
        String reason = decision.reason() == null || decision.reason().isBlank()
                ? decision.verdict().name() : decision.reason();
        if (decision.answeredWithoutRetrieval()) {
            HarnessRoutePolicy.forceRefuse(state.intent);
            state.intent.setRoutingStrategy("COURSE_SCOPE_GATE");
            state.intent.setReason(reason);
            state.routingMode = IntentClassifierService.MODE_REFUSE;
            state.scopeReply = decision.outOfScope()
                    ? refusalMessage(decision.studentMessage(), state.courseId)
                    : replyOrFallback(decision.studentMessage(), state.courseId);
            return;
        }
        if (decision.verdict() == CourseScopeGateService.Verdict.TEACHER_MATTER) {
            state.routingMode = IntentClassifierService.MODE_ESCALATE;
            state.intent.setMode(IntentClassifierService.MODE_ESCALATE);
            state.intent.setSubIntent("TEACHER_POLICY");
            state.intent.setRequiresCourseMaterial(false);
            state.intent.setRoutingStrategy("COURSE_SCOPE_GATE");
            state.intent.setReason(reason);
            return;
        }
        if (decision.verdict() == CourseScopeGateService.Verdict.GREETING) {
            state.routingMode = IntentClassifierService.MODE_CURRICULUM;
            state.intent.setMode(IntentClassifierService.MODE_CURRICULUM);
            state.intent.setSubIntent(IntentClassifierService.MODE_CURRICULUM);
            state.intent.setRequiresCourseMaterial(false);
            state.intent.setRoutingStrategy("COURSE_SCOPE_GATE");
            state.intent.setReason(reason);
            return;
        }
        if (preserveAuthorizedRoute && !"Answering only the permitted part".equals(decision.reason())) {
            return;
        }
        // IN_COURSE: the scope model also says what the student wants the tutor to do.
        CourseScopeGateService.StudyIntent studyIntent = decision.studyIntent() == null
                ? CourseScopeGateService.StudyIntent.QUESTION : decision.studyIntent();
        if (decision.domain() != null) {
            state.intent.setDomain(decision.domain());
        }
        if (studyIntent == CourseScopeGateService.StudyIntent.CODE_HELP) {
            state.routingMode = IntentClassifierService.MODE_CODE;
            state.intent.setMode(IntentClassifierService.MODE_CODE);
            state.intent.setSubIntent("CODE_HELP");
            state.intent.setRequiresCourseMaterial(false);
            state.intent.setRoutingStrategy("COURSE_SCOPE_GATE");
            state.intent.setReason(reason);
            state.intent.setAnswerPolicy("Guide only: explain, hint, review, debug, or suggest next steps. Do not complete homework/full solutions.");
            return;
        }
        state.routingMode = IntentClassifierService.MODE_RAG;
        state.intent.setMode(IntentClassifierService.MODE_RAG);
        state.intent.setRequiresCourseMaterial(true);
        state.intent.setRoutingStrategy("COURSE_SCOPE_GATE");
        state.intent.setReason(reason);
        state.followUp = studyIntent == CourseScopeGateService.StudyIntent.FOLLOW_UP;
        state.topiclessStudyStart = studyIntent == CourseScopeGateService.StudyIntent.START_NO_TOPIC;
        switch (studyIntent) {
            case START_TOPIC, START_NO_TOPIC -> {
                state.intent.setSubIntent("LEARNING_PATH");
                state.intent.setAnswerPolicy("Propose a numbered lesson path from course material. Do not dump a full definition yet.");
            }
            case WHAT_NEXT -> {
                state.intent.setSubIntent("EXPLAIN_CONCEPT");
                state.intent.setAnswerPolicy("Suggest related review or the next concept for the current question. Do not start a numbered Bài 1-2-3 path.");
            }
            case FOLLOW_UP -> state.intent.setSubIntent(
                    state.sessionTopic != null && !state.sessionTopic.isBlank() ? "LESSON_TEACH" : "EXPLAIN_CONCEPT");
            default -> state.intent.setSubIntent("EXPLAIN_CONCEPT");
        }
        state.scopedQuestion = decision.rewrittenQuestion(state.question);
        if (state.scopedQuestion != null && decision.studentMessage() != null
                && !decision.studentMessage().isBlank()) {
            // The ask-back is written by the scope model from the course context, per question.
            state.scopeClarification = decision.studentMessage().strip();
        }
    }

    /**
     * The refusal the scope model wrote from the course context. The fixed sentence is only
     * a fallback for a model reply without one.
     */
    static String refusalMessage(String generated, String courseId) {
        if (generated != null && !generated.isBlank()) return generated.strip();
        return "Câu hỏi này nằm ngoài phạm vi môn " + courseId + " nên mình xin phép không trả lời. "
                + "Nếu bạn đang liên hệ nó với một nội dung trong môn, bạn nói rõ thêm giúp mình nhé.";
    }

    /** The model's reply to small talk or an unclear message; the fixed sentence is only a fallback. */
    static String replyOrFallback(String generated, String courseId) {
        if (generated != null && !generated.isBlank()) return generated.strip();
        return "Bạn muốn hỏi phần nào của môn " + courseId + "? Bạn nói rõ chủ đề hoặc câu hỏi giúp mình nhé.";
    }

    /**
     * True when the turn delivers a lesson. The scope model writes its ask-back before any material
     * is read ("Môn PRJ301 có đề cập đến phần này, nên mình có thể hỗ trợ bạn"), so above an
     * escalation or a busy notice it promised help the next line withdrew.
     */
    static boolean answerTeaches(CourseRagAnswer answer) {
        return answer != null
                && !Boolean.TRUE.equals(answer.getEscalationRecommended())
                && answer.getAnswerStatus() != com.ragapi.dto.AnswerStatus.INSUFFICIENT_MATERIAL
                && answer.getAnswerStatus() != com.ragapi.dto.AnswerStatus.ROADMAP
                && !StudentFacingMessages.isUnavailableMessage(answer.getAnswer());
    }

    /**
     * What the student's own question takes for granted that the course does not have: a chapter
     * number beyond the last chapter, or a method, annotation or tag no material mentions. Null when
     * there is nothing to correct or it cannot be checked.
     */
    private String premiseNote(String question, String courseId, String classId) {
        try {
            if (queries.chapterExcerptCache != null) {
                queries.chapterExcerptCache.loadCourse(courseId);
                List<String> titles = queries.chapterExcerptCache.chapters(courseId).stream()
                        .map(com.ragapi.harness.curriculum.CourseChapterExcerptCache.ChapterExcerpt::title)
                        .toList();
                var missingChapter = com.ragapi.harness.util.MissingChapterNote.forQuestion(question, titles);
                if (missingChapter.isPresent()) {
                    return StudentFacingMessages.chapterNotInMaterial(courseId,
                            missingChapter.get().chapter(), missingChapter.get().highest());
                }
            }
            if (queries.nameLookup != null) {
                List<String> names = queries.nameLookup.namesMissingFromCourse(courseId, classId, question);
                if (!names.isEmpty()) {
                    return StudentFacingMessages.namesNotInMaterialNote(courseId, names);
                }
            }
        } catch (RuntimeException checkFailed) {
            log.warn("Premise check of the student question failed: {}", checkFailed.getMessage());
        }
        return null;
    }

    /** Puts the clarification above the answer, once. */
    static String withClarification(String answer, String clarification) {
        if (clarification == null || clarification.isBlank() || answer == null || answer.isBlank()) return answer;
        if (answer.contains(clarification)) return answer;
        return "> " + clarification.replace("\n", " ").strip() + "\n\n" + answer.stripLeading();
    }

    private void chooseAnswer(TurnState state, AiQueryRequest request) throws IOException {
            state.pedagogicalContext = state.tutorGuidance.tutorContext();
            String understandingSignals = "";
            try {
                understandingSignals = queries.aiConversationService.buildRecentUnderstandingSignals(
                        request.getConversationId(), state.userId);
            } catch (RuntimeException signalError) {
                log.warn("Understanding-check signals unavailable; continuing without them: {}",
                        signalError.getMessage());
            }
            StudentLearningContext learningContext = queries.studentLearningContextService.resolve(
                    state.userId,
                    state.courseId,
                    state.classId,
                    state.question,
                    state.sessionTopic,
                    state.recentHistoryContext,
                    understandingSignals
            );
            String learnerContext = learningContext.promptBlock();
            // Keep a short memory fallback when structured context is empty but course memory exists.
            if (learnerContext.isBlank()) {
                learnerContext = queries.studentCourseMemoryService.buildTutorContext(state.userId, state.courseId);
            }
            if (state.improvePlanIntent != null) {
                learnerContext = appendTutorContext(learnerContext, improvePlanContextBlock(state.improvePlanIntent));
            }
            if (!state.recentHistoryContext.isBlank()) {
                learnerContext = learnerContext.isBlank()
                        ? "- Recent session history:\n" + state.recentHistoryContext
                        : learnerContext + "\n- Recent session history:\n" + state.recentHistoryContext;
            }
            if (!understandingSignals.isBlank()) {
                String block = "- Recent understanding-check results in this conversation (oldest first):\n"
                        + understandingSignals;
                learnerContext = learnerContext.isBlank() ? block : learnerContext + "\n" + block;
            }
            if (!state.persistTurn) {
                String checkHint = "- The student is checking their multiple-choice state.answer to the current lesson. "
                        + "Say whether the chosen option is correct, name the right option, and explain briefly from the material. "
                        + "Do not start a new learning path or ask them to send another chat message.";
                learnerContext = learnerContext.isBlank() ? checkHint : learnerContext + "\n" + checkHint;
            }
            if (state.persistTurn && "LEARNING_PATH".equals(state.intent.getSubIntent())) {
                String chapterHints = queries.tutorSessionService.courseChapterTitleHints(state.courseId);
                if (!chapterHints.isBlank()) {
                    learnerContext = learnerContext.isBlank()
                            ? chapterHints
                            : learnerContext + "\n" + chapterHints;
                }
            }
            boolean refuseWorker = IntentClassifierService.MODE_REFUSE.equals(state.routingMode)
                    || (Boolean.FALSE.equals(state.intent.getRequiresCourseMaterial())
                    && ("CONVERSATIONAL".equals(state.intent.getSubIntent())
                    || "OFF_TOPIC".equals(state.intent.getSubIntent())));
            String teachingMode = state.persistTurn ? state.intent.getSubIntent() : "EXPLAIN_CONCEPT";
            boolean learningPathOnly = "LEARNING_PATH".equalsIgnoreCase(teachingMode)
                    || state.topiclessStudyStart;
            // A standalone question from a student with no teacher directive is answered from the
            // course material alone, so the answer is safe to cache and reuse for classmates.
            boolean sharedAnswer = isSharedStandaloneQuestion(state, request, refuseWorker, learningPathOnly, teachingMode);
            // The turn pipeline (flag on): Worker 2 plans the turn from rules and the conversation's learner
            // state before anything is written. Greetings, scope replies, refusals and learning paths keep
            // their own path and are not planned.
            boolean planned = queries.plansTurns()
                    && !refuseWorker
                    && !learningPathOnly
                    && state.scopeReply == null
                    && !IntentClassifierService.MODE_CURRICULUM.equals(state.routingMode);
            if (planned) {
                if (shouldChooseStrategy(state, refuseWorker, learningPathOnly)) {
                    state.strategyChoice = queries.strategyExperiments.choose(state.userId, state.courseId,
                            state.scopedQuestion == null ? state.question : state.scopedQuestion);
                }
                state.turnPlan = planTurn(state, request, sharedAnswer, learningContext, teachingMode);
                state.turnPlannedAt = java.time.Instant.now();
                // An open question, a mistake to re-teach or the learner's own context makes the answer
                // this student's: it is neither read from nor stored to the class's shared cache.
                sharedAnswer = sharedAnswer && state.turnPlan.shareable();
            }
            TeachingPlan teachingPlan = null;
            boolean chapterInMemory = queries.chapterExcerptCache != null
                    && queries.chapterExcerptCache.match(state.courseId, state.question).isPresent();
            if (chapterInMemory && embedsTeachingBehavior(refuseWorker, learningPathOnly, state.guidedLesson, false)) {
                log.info("Skipping teaching-behavior embedding; indexed chapter is already in memory (courseId={})",
                        state.courseId);
            }
            if (!sharedAnswer && embedsTeachingBehavior(refuseWorker, learningPathOnly, state.guidedLesson, chapterInMemory)) {
                String domain = state.intent.getDomain() != null && !state.intent.getDomain().isBlank()
                        ? state.intent.getDomain()
                        : request.getHarnessDomain();
                teachingPlan = queries.teachingOrchestrator.resolvePlan(
                        state.userId, state.courseId, state.classId, state.question, domain, teachingMode, state.sessionSupportLevel);
                String planBlock = queries.teachingOrchestrator.promptBlock(teachingPlan);
                if (!planBlock.isBlank()) {
                    // Style rules first so a long support-level note cannot push them out.
                    state.pedagogicalContext = state.pedagogicalContext.isBlank()
                            ? planBlock
                            : planBlock + "\n" + state.pedagogicalContext;
                }
            }
            // One primary explanation strategy, chosen from this student's own
            // understanding-check results (tried first, then the proven one).
            // Shared answers get a strategy too: it shapes the prompt and picks the cache variant,
            // so classmates on the same strategy still reuse one answer.
            if (planned) {
                if (state.strategyChoice != null) {
                    // The plan carries the strategy as a protected part of Worker 1's prompt, and only for
                    // actions that teach; it is not pasted into the pedagogical context as well.
                    log.info("Teaching strategy for {}/{}: {} ({}, planned {}{})", state.userId, state.courseId,
                            state.strategyChoice.code(), state.strategyChoice.exploring() ? "trying" : "proven",
                            state.turnPlan.action(), state.turnPlan.hasStrategy() ? "" : ", not used for this action");
                }
            } else if (shouldChooseStrategy(state, refuseWorker, learningPathOnly)) {
                state.strategyChoice = queries.strategyExperiments.choose(state.userId, state.courseId,
                        state.scopedQuestion == null ? state.question : state.scopedQuestion);
                if (state.strategyChoice != null && !sharedAnswer) {
                    String strategyBlock = primaryStrategyBlock(state.strategyChoice);
                    state.pedagogicalContext = state.pedagogicalContext.isBlank()
                            ? strategyBlock
                            : strategyBlock + "\n" + state.pedagogicalContext;
                }
                if (state.strategyChoice != null) {
                    log.info("Teaching strategy for {}/{}: {} ({}{})", state.userId, state.courseId,
                            state.strategyChoice.code(), state.strategyChoice.exploring() ? "trying" : "proven",
                            sharedAnswer ? ", shared answer" : "");
                }
            }
            if ("LEARNING_PATH".equalsIgnoreCase(teachingMode)) {
                state.pedagogicalContext = appendTutorContext(
                        state.pedagogicalContext,
                        learningPathSupportContext(state.sessionSupportLevel)
                );
            }
            // When a TeachingPlan prompt block already carries ACTIVE SUPPORT LEVEL, do not paste again.
            if (teachingPlan == null
                    && ("LESSON_TEACH".equalsIgnoreCase(teachingMode)
                    || "LESSON_DEEP_PATH".equalsIgnoreCase(teachingMode)
                    || !"STANDARD".equalsIgnoreCase(state.sessionSupportLevel))) {
                state.pedagogicalContext = appendTutorContext(
                        state.pedagogicalContext,
                        supportLevelTutorContext(state.sessionSupportLevel)
                );
            }
            if (state.guidedLesson) {
                state.pedagogicalContext = appendTutorContext(
                        state.pedagogicalContext,
                        "- Act as the student's responsible course teacher and personal tutor. "
                                + "Open the selected source chapter, explain its main idea step by step, "
                                + "use an example supported by that chapter, and check understanding. "
                                + "Do not replace the selected chapter with a merely similar search result."
                );
            }
            String pathContext = LearningPathParser.activePathContext(state.sessionSuggestedTopics);
            if (!pathContext.isBlank()
                    && ("LESSON_TEACH".equalsIgnoreCase(teachingMode)
                    || "LESSON_DEEP_PATH".equalsIgnoreCase(teachingMode))) {
                learnerContext = learnerContext.isBlank()
                        ? pathContext
                        : pathContext + "\n" + learnerContext;
            }
            // A follow-up arrives already rewritten by the scope model into the full question;
            // only when it kept the student's words does retrieval lean on the session topic.
            String retrievalHint = state.followUp && state.scopedQuestion == null ? state.sessionTopic : null;
            // The question the answer is built for: the course reading when the scope gate made one.
            String askQuestion = state.scopedQuestion == null ? state.question : state.scopedQuestion;
            if (state.scopedQuestion != null) {
                // Only the course reading goes to the tutor: quoting the student's everyday word
                // made the model report that the material lacks it, which escalated.
                String scopeHint = "- The student's question, in course terms, is: \"" + state.scopedQuestion
                        + "\". Teach exactly that from the course material. A sentence above the answer "
                        + "already links the student's own wording to this topic: do not repeat it, do not "
                        + "discuss the student's original wording. Every fact must come from COURSE MATERIAL CONTEXT; "
                        + "when the material cannot teach it, follow MATERIAL COVERAGE instead of using outside knowledge.";
                learnerContext = learnerContext.isBlank() ? scopeHint : scopeHint + "\n" + learnerContext;
            }
            boolean courseGreeting = IntentClassifierService.MODE_CURRICULUM.equals(state.routingMode);
            if (state.scopeReply != null) {
                state.ragAnswer = CourseRagAnswer.builder()
                        .answer(state.scopeReply)
                        .confidence(1.0)
                        .sources(List.of())
                        .sourceEvidence(List.of())
                        .groundingType("NONE")
                        .escalationRecommended(false)
                        .build();
            } else if (courseGreeting) {
                state.intent.setMode(IntentClassifierService.MODE_CURRICULUM);
                state.intent.setSubIntent(IntentClassifierService.MODE_CURRICULUM);
                state.intent.setRequiresCourseMaterial(false);
                state.ragAnswer = CourseRagAnswer.builder()
                        .answer(queries.curriculumOverviewService.newChatWelcomeMarkdown(state.courseId))
                        .confidence(1.0)
                        .sources(List.of())
                        .sourceEvidence(List.of())
                        .groundingType("COURSE_CURRICULUM")
                        .escalationRecommended(false)
                        .build();
            } else if (refuseWorker) {
                state.ragAnswer = queries.courseAnswerService.answerTutorInteraction(
                        askQuestion, state.courseId, state.intent.getSubIntent(),
                        state.pedagogicalContext, learnerContext, state.recentHistoryContext);
            } else if (sharedAnswer && state.turnPlan != null) {
                state.ragAnswer = queries.courseAnswerService.askPlannedTurn(
                        askQuestion, state.courseId, state.classId, null, null, teachingMode, null, null,
                        state.turnPlan);
            } else if (sharedAnswer) {
                state.ragAnswer = state.strategyChoice == null
                        ? queries.courseAnswerService.askWithConfidence(
                                askQuestion, state.courseId, state.classId, teachingMode, null)
                        : queries.courseAnswerService.askSharedWithStrategy(
                                askQuestion, state.courseId, state.classId, teachingMode,
                                state.strategyChoice.code(), primaryStrategyBlock(state.strategyChoice));
            } else if (state.provenanceIntent != null && state.turnPlan != null) {
                state.ragAnswer = queries.courseAnswerService.askPlannedProvenanceTurn(
                        askQuestion, state.courseId, state.classId, state.pedagogicalContext, learnerContext,
                        state.provenanceIntent, teachingPlan, state.turnPlan);
            } else if (state.provenanceIntent != null) {
                state.ragAnswer = queries.courseAnswerService.askWithImprovePlanContext(
                        askQuestion, state.courseId, state.classId, state.pedagogicalContext, learnerContext,
                        state.provenanceIntent, teachingPlan);
            } else if (state.topiclessStudyStart) {
                // "I want to study" with no topic: offer the opening lessons, no retrieval, no escalation.
                state.ragAnswer = CourseRagAnswer.builder()
                        .answer(queries.learningPathGroundingService.guidanceAnswer(state.courseId))
                        .confidence(1.0)
                        .sources(List.of())
                        .sourceEvidence(List.of())
                        .groundingType("NONE")
                        .escalationRecommended(false)
                        .build();
            } else if ("LEARNING_PATH".equalsIgnoreCase(teachingMode)) {
                state.ragAnswer = queries.courseAnswerService.retrieveLearningPath(
                        askQuestion, state.courseId, state.classId, state.pedagogicalContext, learnerContext, retrievalHint);
            } else if (state.turnPlan != null) {
                state.ragAnswer = queries.courseAnswerService.askPlannedTurn(
                        askQuestion, state.courseId, state.classId, state.pedagogicalContext, learnerContext,
                        teachingMode, retrievalHint, teachingPlan, state.turnPlan);
            } else if (teachingPlan != null || !state.pedagogicalContext.isBlank() || !learnerContext.isBlank()) {
                state.ragAnswer = queries.courseAnswerService.askWithPersonalizedTutorContext(
                        askQuestion, state.courseId, state.classId, state.pedagogicalContext, learnerContext,
                        teachingMode, retrievalHint, teachingPlan);
            } else {
                state.ragAnswer = queries.courseAnswerService.askWithConfidence(
                        askQuestion, state.courseId, state.classId, teachingMode, retrievalHint);
            }
            if (answerTeaches(state.ragAnswer)) {
                // A premise the material contradicts, read from the student's own words, replaces the
                // scope model's ask-back: that ask-back is written before any material is read.
                String premiseNote = premiseNote(state.question, state.courseId, state.classId);
                String lead = premiseNote != null ? premiseNote : state.scopeClarification;
                if (lead != null) {
                    state.ragAnswer.setAnswer(withClarification(state.ragAnswer.getAnswer(), lead));
                }
            }
            state.answer = state.ragAnswer.getAnswer();
            state.lessonSuggestions = courseGreeting
                    ? List.of()
                    : LearningPathParser.parseLessonSuggestions(state.answer);
            if (!courseGreeting
                    && ("LEARNING_PATH".equalsIgnoreCase(state.intent.getSubIntent())
                    || state.topiclessStudyStart)) {
                state.lessonSuggestions = queries.learningPathGroundingService.ground(
                        state.courseId,
                        state.scopedQuestion == null ? state.question : state.scopedQuestion,
                        state.lessonSuggestions,
                        state.ragAnswer.getSourceEvidence(),
                        state.sessionSupportLevel,
                        state.topiclessStudyStart
                );
                applyGroundedLearningPath(state.ragAnswer, state.lessonSuggestions, state.sessionSupportLevel);
                state.answer = state.ragAnswer.getAnswer();
            } else if (teachingPlan != null
                    && state.answer != null
                    && !state.answer.isBlank()
                    && !StudentFacingMessages.isUnavailableMessage(state.answer)) {
                String sessionKey = request.getTutorSessionId();
                if (state.ragAnswer.getCacheHitMetadata() != null) {
                    queries.teachingOrchestrator.commitCacheHit(teachingPlan, sessionKey);
                } else {
                    queries.teachingOrchestrator.commitApplied(teachingPlan, sessionKey);
                }
            } else if (teachingPlan != null
                    && (state.answer == null || state.answer.isBlank() || StudentFacingMessages.isUnavailableMessage(state.answer))) {
                queries.teachingOrchestrator.commitFailed(
                        teachingPlan, request.getTutorSessionId(), "Generation returned no usable state.answer");
            }

    }

    private ResponseEntity<?> saveTurn(
            TurnState state,
            AiQueryRequest request,
            String userName,
            String userEmail
    ) {
            QuestionEscalation questionEscalation = null;
            String conversationId = null;
            String userMessageId = null;
            String assistantMessageId = null;
            TutorSession tutorSessionState = null;

            queries.generationGate.checkpoint();
            if (state.persistTurn && state.userId != null && !state.userId.isBlank()) {
                if (state.courseId != null && !state.courseId.isBlank()) {
                    queries.studentCourseMemoryService.recordInteraction(
                            state.userId,
                            state.courseId,
                            state.classId,
                            state.question,
                            state.answer
                    );
                }

                if (Boolean.TRUE.equals(state.ragAnswer.getEscalationRecommended())
                        && LearningMemoryText.canAutoEscalate(state.question)) {
                    questionEscalation = queries.mentorEscalationService.createQuestionEscalation(
                            state.userId,
                            userEmail != null ? userEmail : "user@example.com",
                            userName != null ? userName : state.userId,
                            state.question,
                            state.answer,
                            state.courseId,
                            state.classId
                    );
                }

                var savedExchange = queries.aiConversationService.saveExchangeWithMessages(
                        state.userId,
                        request.getConversationId(),
                        state.courseId,
                        state.classId,
                        state.question,
                        state.answer,
                        questionEscalation != null ? questionEscalation.getId() : null,
                        state.routingMode,
                        state.ragAnswer.getConfidence(),
                        state.ragAnswer.getSources(),
                        state.ragAnswer.getSourceEvidence(),
                        state.ragAnswer.getGroundingType(),
                        strategyTag(state),
                        com.ragapi.dto.AnswerStatus.nameOf(state.ragAnswer.getAnswerStatus())
                );
                // A use counts once the answer written in the strategy is saved for the student.
                var savedStrategy = strategyTag(state);
                if (savedStrategy != null && queries.strategyExperiments != null) {
                    queries.strategyExperiments.recordUse(state.userId, state.courseId, savedStrategy.code());
                }
                conversationId = savedExchange.conversationId();
                userMessageId = savedExchange.userMessageId();
                assistantMessageId = savedExchange.assistantMessageId();
                recordTurnState(state, conversationId, assistantMessageId);
                if (request.getTutorSessionId() != null && !request.getTutorSessionId().isBlank()) {
                    queries.aiConversationService.attachExchangeToTutorSession(
                            conversationId,
                            userMessageId,
                            assistantMessageId,
                            request.getTutorSessionId(),
                            request.getSessionPhase() == null ? "TEACH" : request.getSessionPhase()
                    );
                    tutorSessionState = queries.tutorSessionService.recordStudentTurn(
                            request.getTutorSessionId(), conversationId);
                    if (!state.lessonSuggestions.isEmpty()
                            && "LEARNING_PATH".equalsIgnoreCase(state.intent.getSubIntent())) {
                        tutorSessionState = queries.tutorSessionService.applyLearningPath(
                                request.getTutorSessionId(), state.question, state.lessonSuggestions);
                    }
                }
            }

            AiQueryResponse response = new AiQueryResponse();
            boolean escalated = questionEscalation != null;
            response.setMode(state.routingMode);
            response.setIntentReason(state.intent.getReason());
            response.setIntentConfidence(state.intent.getConfidence());
            applyIntentMetadata(response, state.intent);
            response.setAnswer(escalated ? state.ragAnswer.getAnswer() : state.answer);
            response.setConfidence(state.ragAnswer.getConfidence());
            response.setSources(state.ragAnswer.getSources());
            response.setSourceEvidence(state.ragAnswer.getSourceEvidence());
            response.setGroundingType(state.ragAnswer.getGroundingType());
            response.setAnswerStatus(com.ragapi.dto.AnswerStatus.nameOf(state.ragAnswer.getAnswerStatus()));
            response.setEscalated(escalated);
            boolean aiUnavailableEscalation = escalated
                    && state.ragAnswer.getEscalationReason() != null
                    && state.ragAnswer.getEscalationReason().startsWith("All eligible LLM providers failed");
            response.setOutcome(escalated
                    ? (aiUnavailableEscalation ? "AI_UNAVAILABLE" : "NEEDS_MENTOR")
                    : (StudentFacingMessages.isUnavailableMessage(state.answer) ? "AI_UNAVAILABLE" : "ANSWERED"));
            response.setEscalationReason(escalated ? state.ragAnswer.getEscalationReason() : null);
            response.setConversationId(conversationId != null && !conversationId.isBlank()
                    ? conversationId
                    : (request.getConversationId() == null ? "" : request.getConversationId()));
            response.setUserMessageId(userMessageId);
            response.setAssistantMessageId(assistantMessageId);
            response.setCourseId(state.courseId);
            response.setSupportLevel(state.canonicalSupportLevel);
            com.ragapi.service.chat.AiConversationService.TeachingStrategyTag usedStrategy = strategyTag(state);
            if (usedStrategy != null && !escalated) {
                response.setTeachingStrategy(usedStrategy.code());
                response.setTeachingStrategyName(usedStrategy.name());
                response.setTeachingStrategyReason(usedStrategy.reason());
                response.setTeachingStrategyExploring(usedStrategy.exploring());
            }
            response.setClickedSuggestion(request.getClickedSuggestion());
            response.setTutorSessionId(request.getTutorSessionId());
            response.setSessionPhase(tutorSessionState == null
                    ? (request.getSessionPhase() == null ? "TEACH" : request.getSessionPhase())
                    : tutorSessionState.getPhase());
            if (questionEscalation != null) {
                response.setQuestionEscalationId(questionEscalation.getId());
            }
            if (!state.lessonSuggestions.isEmpty()
                    && ("LEARNING_PATH".equalsIgnoreCase(state.intent.getSubIntent())
                    || state.topiclessStudyStart)) {
                response.setNextImproveSuggestions(state.lessonSuggestions);
            }
            if (tutorSessionState != null && tutorSessionState.getSuggestedTopics() != null) {
                response.setSuggestedTopics(tutorSessionState.getSuggestedTopics());
            }
            applyDailyQuota(response, state.userId, state.courseId);

            return ResponseEntity.ok(response);
    }

    /**
     * Worker 2: the turn's plan, from rules over what routing, the learner context and the
     * conversation's learner state already know. No model is called.
     */
    private com.ragapi.harness.turn.TurnPlan planTurn(
            TurnState state,
            AiQueryRequest request,
            boolean sharedAnswer,
            StudentLearningContext learningContext,
            String teachingMode
    ) {
        boolean remediation = queries.isUnderstandingRemediation(state.question)
                || "UNDERSTANDING_REMEDIATION".equalsIgnoreCase(request.getInteractionType());
        com.ragapi.harness.turn.ObservedError observedError = remediation
                ? queries.learnerTurnStates.resolveObservedError(state.userId,
                        request.getOriginAssistantMessageId(), request.getUnderstandingAttemptId())
                : null;
        String remediationConcept = remediation && state.provenanceIntent != null
                ? state.provenanceIntent.getLearningObjective()
                : null;
        com.ragapi.harness.turn.LearnerTurnState learnerState = state.persistTurn
                ? queries.learnerTurnStates.load(request.getConversationId())
                : com.ragapi.harness.turn.LearnerTurnState.initial(request.getConversationId());
        var strategy = state.strategyChoice;
        com.ragapi.harness.turn.TurnPlan plan = queries.turnPlanner.plan(
                com.ragapi.harness.turn.TurnPlannerInput.builder()
                        .turnId(currentTraceId())
                        .question(state.question)
                        .scopedQuestion(state.scopedQuestion)
                        .teachingMode(teachingMode)
                        .sessionPhase(state.sessionPhase)
                        .sessionTopic(state.sessionTopic)
                        .persistTurn(state.persistTurn)
                        .guidedLesson(state.guidedLesson)
                        .finishedWorkReview(CourseAnswerRequestPolicyService.isFinishedWorkReview(state.question))
                        .understandingRemediation(remediation)
                        .remediationError(observedError)
                        .remediationConcept(remediationConcept)
                        .learningPath(false)
                        .topiclessStudyStart(state.topiclessStudyStart)
                        .provenance(state.provenanceIntent != null)
                        .followUp(state.followUp)
                        .standaloneShareable(sharedAnswer)
                        .supportLevel(state.sessionSupportLevel)
                        .strategyCode(strategy == null ? null : strategy.code())
                        .strategyInstruction(strategy == null ? null : primaryStrategyBlock(strategy))
                        .learnerState(learnerState)
                        .learningContext(learningContext)
                        .build());
        log.info("Turn plan: turnId={}, action={}, shareable={}, probe={}, longQuiz={}, deepStudy={}, "
                        + "strategy={}, pending={}, observedError={}, stateVersion={}, reasons={}",
                plan.turnId(), plan.action(), plan.shareable(), plan.probeAllowed(), plan.longQuizRequested(),
                plan.deepStudyRequested(), plan.strategyCode(),
                plan.respondsTo() == null ? null : plan.respondsTo().itemId(),
                plan.observedError() == null ? null : plan.observedError().attemptId(),
                plan.baseStateVersion(), plan.reasons());
        return plan;
    }

    /**
     * After the exchange is saved: what the planned turn did goes into the conversation's learner state
     * (the probe it asked becomes the open question, a checked attempt closes its item, a re-teach
     * consumes the error it aimed at). Retries and late completions are handled by the state's version.
     */
    private void recordTurnState(TurnState state, String conversationId, String assistantMessageId) {
        if (state.turnPlan == null || queries.learnerTurnStates == null) {
            return;
        }
        boolean delivered = answerTeaches(state.ragAnswer)
                && state.ragAnswer.getAnswerStatus() != com.ragapi.dto.AnswerStatus.GENERATION_UNAVAILABLE
                && state.ragAnswer.getAnswerStatus() != com.ragapi.dto.AnswerStatus.VERIFICATION_UNAVAILABLE;
        boolean strategyIncluded = state.ragAnswer != null && state.ragAnswer.isTeachingStrategyApplied();
        com.ragapi.harness.turn.StrategyTrace strategy = com.ragapi.harness.turn.StrategyTrace.of(
                state.turnPlan.strategyCode(),
                state.ragAnswer == null ? null : strategyIncluded,
                delivered,
                state.answer);
        queries.learnerTurnStates.applyTurn(com.ragapi.harness.turn.TurnOutcome.of(
                state.turnPlan, state.turnPlannedAt, conversationId, assistantMessageId, delivered, state.answer,
                strategy));
    }

    /**
     * Questions that stand on their own ("What is a Servlet?") are answered without the student's
     * memory, plan or strategy, so the answer holds no personal data and the shared answer cache
     * can store and serve it. Follow-ups, lessons, re-teaching after a quiz, improve-plan turns and
     * students with an active teacher directive keep the fully personalized path.
     */
    private boolean isSharedStandaloneQuestion(
            TurnState state, AiQueryRequest request, boolean refuseWorker, boolean learningPathOnly, String teachingMode) {
        String directive = state.tutorGuidance == null ? null : state.tutorGuidance.tutorContext();
        return state.persistTurn
                && !refuseWorker
                && !learningPathOnly
                && !state.guidedLesson
                && state.provenanceIntent == null
                && state.improvePlanIntent == null
                && (request.getCodeSnippet() == null || request.getCodeSnippet().isBlank())
                && !"LESSON_TEACH".equalsIgnoreCase(teachingMode)
                && !"LESSON_DEEP_PATH".equalsIgnoreCase(teachingMode)
                && "STANDARD".equalsIgnoreCase(state.sessionSupportLevel)
                && (directive == null || directive.isBlank())
                && !queries.isUnderstandingRemediation(state.question)
                && !CourseAnswerRequestPolicyService.isFinishedWorkReview(state.question)
                && !state.followUp;
    }

    private boolean shouldChooseStrategy(TurnState state, boolean refuseWorker, boolean learningPathOnly) {
        return queries.strategyExperiments != null
                && state.persistTurn
                && !refuseWorker
                && !learningPathOnly
                && !state.guidedLesson
                // A finished-work review grades the student's work; a strategy block made the
                // model teach a fresh lesson instead of grading.
                && !CourseAnswerRequestPolicyService.isFinishedWorkReview(state.question)
                && state.userId != null && !state.userId.isBlank()
                && state.courseId != null && !state.courseId.isBlank();
    }

    static String primaryStrategyBlock(com.ragapi.harness.behavior.StrategyExperimentService.StrategyChoice choice) {
        return com.ragapi.harness.behavior.StrategyPromptBlock.of(choice);
    }

    /**
     * Only an explanation actually written in the chosen strategy is tagged and credited. Cache hits
     * qualify: the answer cache is keyed by strategy, and personalized answers never read it.
     */
    private static com.ragapi.service.chat.AiConversationService.TeachingStrategyTag strategyTag(TurnState state) {
        if (state.strategyChoice == null
                || state.ragAnswer == null
                || !state.ragAnswer.isTeachingStrategyApplied()
                || state.answer == null || state.answer.isBlank()
                || StudentFacingMessages.isUnavailableMessage(state.answer)) {
            return null;
        }
        return new com.ragapi.service.chat.AiConversationService.TeachingStrategyTag(
                state.strategyChoice.code(),
                state.strategyChoice.name(),
                state.strategyChoice.reason(),
                state.strategyChoice.exploring());
    }

    private static final class TurnState {
        com.ragapi.harness.behavior.StrategyExperimentService.StrategyChoice strategyChoice;
        String userId;
        String question;
        String courseId;
        String classId;
        String canonicalSupportLevel;
        boolean persistTurn;
        String recentHistoryContext;
        String sessionTopic;
        String sessionPhase;
        String sessionSupportLevel;
        List<String> sessionSuggestedTopics;
        String routingMode;
        IntentClassification intent;
        boolean guidedLesson;
        RagQueryIntent improvePlanIntent;
        RagQueryIntent provenanceIntent;
        PedagogicalDirectiveService.TutorGuidanceSnapshot tutorGuidance;
        String pedagogicalContext;
        String answer;
        List<SuggestionItem> lessonSuggestions;
        CourseRagAnswer ragAnswer;
        /** Set when the course scope gate refused the question as off-course. */
        String scopeReply;
        /** The course reading of the question when it differs. */
        String scopedQuestion;
        /** The scope model read the message as a follow-up of the recent chat. */
        boolean followUp;
        /** The student wants to study but named no topic yet. */
        boolean topiclessStudyStart;
        /** Lecturer-style sentence that checks the course reading, shown above the answer. */
        String scopeClarification;
        /** The planned turn's plan (turn pipeline on); null on the previous path. */
        com.ragapi.harness.turn.TurnPlan turnPlan;
        java.time.Instant turnPlannedAt;
    }
}
