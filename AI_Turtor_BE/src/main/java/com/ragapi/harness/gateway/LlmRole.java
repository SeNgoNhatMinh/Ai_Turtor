package com.ragapi.harness.gateway;

/** Who a model call works for: it decides the provider preference, the budget and the telemetry label. */
public enum LlmRole {
    /** Worker 1: writes the answer the student reads. */
    WRITER,
    /** Worker 3: checks the answer against the material. Its prompt is never cut. */
    REVIEWER,
    /** Worker 2: plans the turn, only when the rules cannot. */
    PLANNER,
    /** The on-demand long quiz. */
    QUIZ,
    /** Any other internal call. */
    UTILITY
}
