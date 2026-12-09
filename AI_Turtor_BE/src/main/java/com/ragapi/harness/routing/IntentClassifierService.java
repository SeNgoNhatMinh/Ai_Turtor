package com.ragapi.harness.routing;

import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import static com.ragapi.harness.util.TechnicalIntentDetector.containsCodeSyntax;
import static com.ragapi.harness.util.TechnicalIntentDetector.hasText;
import static com.ragapi.harness.util.TechnicalIntentDetector.normalize;
import com.ragapi.service.cache.SharedRedisCacheService;

import com.ragapi.dto.IntentClassification;
import com.ragapi.dto.TutorIntentContext;
import com.ragapi.harness.util.HarnessRoutePolicy;
import com.ragapi.harness.util.StudentChatIntentDetector;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;


@Service
@Slf4j
@RequiredArgsConstructor
public class IntentClassifierService {

    private static final long SEMANTIC_CACHE_TTL_SECONDS = 60;
    private static final String INTENT_CACHE = "intent-classification";

    public static final String MODE_RAG = "RAG";
    public static final String MODE_CODE = "CODE";
    public static final String MODE_ESCALATE = "ESCALATE";
    public static final String MODE_REFUSE = "REFUSE";
    public static final String MODE_CURRICULUM = "CURRICULUM";

    private final LlmIntentClassifierService llmIntentClassifierService;
    private final SharedRedisCacheService sharedRedisCache;

    /** On: free text goes to the course context layer instead of keyword rules or a second classifier call. */
    @org.springframework.beans.factory.annotation.Value("${AI_COURSE_SCOPE_GATE_ENABLED:true}")
    private boolean contextLayerEnabled;

    public IntentClassification classify(String message, String codeSnippet, String courseId) {
        return classify(message, codeSnippet, courseId, TutorIntentContext.none());
    }

    public IntentClassification classify(
            String message,
            String codeSnippet,
            String courseId,
            TutorIntentContext intentContext
    ) {
        return classify(message, codeSnippet, courseId, intentContext, false);
    }

    public IntentClassification classify(
            String message,
            String codeSnippet,
            String courseId,
            TutorIntentContext intentContext,
            boolean deferAgent
    ) {
        TutorIntentContext context = intentContext == null ? TutorIntentContext.none() : intentContext;
        String original = safe(message) + "\n" + safe(codeSnippet);
        String text = normalize(original);
        String domain = "GENERAL_STUDY"; // the course context layer sets the real domain
        final String resolvedDomain = domain;

        if (StudentChatIntentDetector.isLessonDeepPath(message)) {
            return base(MODE_RAG,
                    "Student wants deeper angles of the current numbered lesson",
                    0.96,
                    "LESSON_DEEP_PATH",
                    domain,
                    "Propose 3-5 deeper sub-topics of THIS numbered lesson from course material. Do not start the next Bài.",
                    true, "RULE");
        }

        if (StudentChatIntentDetector.isLessonDeepTeach(message)
                || StudentChatIntentDetector.isLessonStart(message)) {
            return base(MODE_RAG,
                    StudentChatIntentDetector.isLessonDeepTeach(message)
                            ? "Student selected a deeper angle of the current numbered lesson"
                            : "Student selected a numbered lesson to study",
                    0.96,
                    "LESSON_TEACH",
                    domain,
                    "Teach this one lesson as a tutor, grounded in course material. Allow a small example when the material supports it.",
                    true, "RULE");
        }

        // Hidden grading / re-teach turns quote the student's filled exercise inside a code fence.
        // They grade a course concept and must never be taken for pasted source (Code Mentor).
        if (CourseAnswerRequestPolicyService.isFinishedWorkReview(message)
                || (message != null && message.stripLeading().startsWith("Ôn lại sau câu "))) {
            return base(MODE_RAG,
                    "Grading or re-teaching the student's finished practice and quiz",
                    0.99,
                    "EXPLAIN_CONCEPT",
                    domain,
                    "Grade the submitted work against the asked concept, grounded in course material.",
                    true, "RULE");
        }

        if (hasText(codeSnippet) || containsCodeSyntax(text)) {
            return base(MODE_CODE,
                    "Explicit code or executable syntax was provided",
                    0.98,
                    "CODE_HELP",
                    domain,
                    "Guide only: explain, hint, review, debug, or suggest next steps. Do not complete homework/full solutions.",
                    false, "RULE");
        }

        // Free text: what it means (course question, greeting, small talk, unclear, off-course)
        // is decided by the course context layer, which reads the admin-written course context.
        if (contextLayerEnabled) {
            return base(MODE_RAG,
                    "Free-text message; the course context layer decides how to answer",
                    0.80,
                    detectRagSubIntent(text),
                    domain,
                    "Course context layer reads the message first; course questions are answered from material.",
                    true, "COURSE_CONTEXT_LAYER");
        }

        String cacheKey = semanticCacheKey(message, codeSnippet, courseId, context.recentHistory(), context.sessionTopic());
        IntentClassification cached = getCachedSemanticIntent(cacheKey);
        if (cached != null) {
            refuseSmallTalkDecision(cached);
            return cached;
        }

        if (deferAgent) {
            return base("AGENT",
                    "Ambiguous turn is decided by the n8n harness agent",
                    0.55,
                    "NEEDS_AGENT",
                    resolvedDomain,
                    "The n8n AI Agent chooses the worker. Do not answer the student.",
                    false, "NEEDS_AGENT");
        }

        IntentClassification agentDecision = llmIntentClassifierService.classify(
                        message, codeSnippet, courseId, context.recentHistory())
                .orElse(null);
        if (agentDecision != null) {
            agentDecision.setRoutingStrategy("HARNESS_AGENT");
        }
        IntentClassification routed = applyHarnessAgentDecision(message, agentDecision, resolvedDomain);
        cacheSemanticIntent(cacheKey, routed);
        return routed;
    }

    /**
     * Applies the same policy the Java agent used, to a decision produced by the n8n AI Agent.
     */
    public IntentClassification applyHarnessAgentDecision(
            String message,
            IntentClassification agentDecision,
            String domain
    ) {
        String resolvedDomain = domain == null || domain.isBlank() ? "GENERAL_STUDY" : domain;
        if (agentDecision != null && !isWorkerMode(agentDecision.getMode())) {
            agentDecision = null;
        }
        if (agentDecision != null) {
            if (agentDecision.getRoutingStrategy() == null || agentDecision.getRoutingStrategy().isBlank()) {
                agentDecision.setRoutingStrategy("HARNESS_AGENT");
            }
            refuseSmallTalkDecision(agentDecision);
            return agentDecision;
        }
        log.info("Harness agent unavailable; using safe course-RAG fallback");
        return base(MODE_RAG,
                "Uncertain intent safely routed to course knowledge",
                0.72,
                detectRagSubIntent(normalize(safe(message))),
                resolvedDomain,
                "Answer from course material and approved knowledge; escalate if evidence is insufficient.",
                true, "SAFE_RAG_FALLBACK");
    }

    private boolean isWorkerMode(String mode) {
        return MODE_RAG.equals(mode)
                || MODE_CODE.equals(mode)
                || MODE_ESCALATE.equals(mode)
                || MODE_REFUSE.equals(mode)
                || MODE_CURRICULUM.equals(mode);
    }

    /** The classifier itself labelled the turn as chat or off-topic: send it to the refuse worker. */
    private void refuseSmallTalkDecision(IntentClassification intent) {
        if (intent == null || !HarnessRoutePolicy.isRefuseDecision(intent)) {
            return;
        }
        String strategy = intent.getRoutingStrategy();
        HarnessRoutePolicy.forceRefuse(intent);
        intent.setRoutingStrategy(strategy);
    }

    private IntentClassification base(
            String mode,
            String reason,
            double confidence,
            String subIntent,
            String domain,
            String answerPolicy,
            boolean requiresCourseMaterial,
            String routingStrategy
    ) {
        return IntentClassification.builder()
                .mode(mode)
                .reason(reason)
                .confidence(confidence)
                .subIntent(subIntent)
                .domain(domain)
                .answerPolicy(answerPolicy)
                .requiresCourseMaterial(requiresCourseMaterial)
                .routingStrategy(routingStrategy)
                .build();
    }


    private String detectRagSubIntent(String text) {
        if (StudentChatIntentDetector.isLessonDeepPath(text)) {
            return "LESSON_DEEP_PATH";
        }
        if (StudentChatIntentDetector.isLessonDeepTeach(text) || StudentChatIntentDetector.isLessonStart(text)) {
            return "LESSON_TEACH";
        }
        return "EXPLAIN_CONCEPT";
    }

    private IntentClassification getCachedSemanticIntent(String key) {
        return sharedRedisCache.get(INTENT_CACHE, key, IntentClassification.class).orElse(null);
    }

    private void cacheSemanticIntent(String key, IntentClassification intent) {
        sharedRedisCache.put(
                INTENT_CACHE,
                key,
                intent,
                Duration.ofSeconds(SEMANTIC_CACHE_TTL_SECONDS)
        );
    }

    private String semanticCacheKey(
            String message, String codeSnippet, String courseId, String recentHistory, String sessionTopic) {
        String input = safe(courseId) + "\u0000" + safe(message) + "\u0000" + safe(codeSnippet)
                + "\u0000" + safe(recentHistory) + "\u0000" + safe(sessionTopic);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception error) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
