package com.ragapi.harness.turn;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Feature flag and limits of the planned turn pipeline (W2 planner, W1 writer, W3 verifier).
 * With {@code enabled=false} every request takes the previous path unchanged: that is the rollback.
 */
@Component
public class TutorTurnPipelineSettings {

    /** Repairs after a failed check are capped at one, whatever the configuration says. */
    public static final int MAX_REPAIRS_CAP = 1;

    private final boolean enabled;
    private final int deadlineSeconds;
    private final int maxRepairs;
    private final boolean llmPlannerEnabled;

    public TutorTurnPipelineSettings(
            @Value("${tutor.turn-pipeline.enabled:false}") boolean enabled,
            @Value("${tutor.turn-pipeline.deadline-seconds:170}") int deadlineSeconds,
            @Value("${tutor.turn-pipeline.max-repairs:1}") int maxRepairs,
            @Value("${tutor.turn-pipeline.llm-planner-enabled:false}") boolean llmPlannerEnabled
    ) {
        this.enabled = enabled;
        this.deadlineSeconds = Math.max(10, deadlineSeconds);
        this.maxRepairs = Math.max(0, Math.min(MAX_REPAIRS_CAP, maxRepairs));
        this.llmPlannerEnabled = llmPlannerEnabled;
    }

    public static TutorTurnPipelineSettings disabled() {
        return new TutorTurnPipelineSettings(false, 170, 1, false);
    }

    public static TutorTurnPipelineSettings enabledForTest() {
        return new TutorTurnPipelineSettings(true, 170, 1, false);
    }

    public boolean enabled() {
        return enabled;
    }

    public int deadlineSeconds() {
        return deadlineSeconds;
    }

    public int maxRepairs() {
        return maxRepairs;
    }

    public boolean llmPlannerEnabled() {
        return llmPlannerEnabled;
    }
}
