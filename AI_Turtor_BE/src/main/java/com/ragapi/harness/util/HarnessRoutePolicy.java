package com.ragapi.harness.util;

import com.ragapi.dto.IntentClassification;
import com.ragapi.harness.routing.IntentClassifierService;

/**
 * Single routing policy for the tutor harness.
 * What a free-text message means is decided by the course context layer
 * (CourseScopeGateService); this class only applies the chosen route.
 * Course retrieval and mentor tickets are not workers for those turns.
 */
public final class HarnessRoutePolicy {

    private HarnessRoutePolicy() {
    }

    public static boolean isRefuseDecision(IntentClassification intent) {
        if (intent == null || intent.getMode() == null) {
            return false;
        }
        if (IntentClassifierService.MODE_REFUSE.equals(intent.getMode())) {
            return true;
        }
        String subIntent = intent.getSubIntent() == null ? "" : intent.getSubIntent();
        return IntentClassifierService.MODE_RAG.equals(intent.getMode())
                && ("OFF_TOPIC".equals(subIntent) || "CONVERSATIONAL".equals(subIntent))
                && !Boolean.TRUE.equals(intent.getRequiresCourseMaterial());
    }

    public static void forceRefuse(IntentClassification intent) {
        intent.setMode(IntentClassifierService.MODE_REFUSE);
        intent.setSubIntent("OFF_TOPIC");
        intent.setRequiresCourseMaterial(false);
        intent.setAnswerPolicy("Refuse non-academic chat. Ask for a course question instead.");
    }
}
