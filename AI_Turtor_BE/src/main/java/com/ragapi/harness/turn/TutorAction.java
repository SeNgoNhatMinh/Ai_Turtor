package com.ragapi.harness.turn;

/**
 * What one tutor turn does. The turn planner (Worker 2) chooses it before Worker 1 writes,
 * and the action decides the output contract, the quality gate and the completion budget.
 */
public enum TutorAction {
    /** Answer a conceptual question from the material. */
    EXPLAIN,
    /** Nudge the student toward the pending item without giving its answer. */
    HINT,
    /** Judge the student's own attempt against the material. */
    CHECK_ATTEMPT,
    /** Teach again a concept the student just got wrong, aimed at the observed error. */
    RETEACH,
    /** Ask one short question to find out what the student does not understand. */
    ASK_DIAGNOSIS,
    /** Summarize what the conversation covered. */
    RECAP,
    /** A full guided lesson on a topic. */
    TEACH_LESSON;

    /** Lesson-shaped actions explain before any check; the others must not be padded into a lesson. */
    public boolean teachesFirst() {
        return this == EXPLAIN || this == RETEACH || this == TEACH_LESSON;
    }

    /** Actions after which Worker 1 may end with at most one short probe question. */
    public boolean allowsProbe() {
        return this == EXPLAIN || this == RETEACH || this == TEACH_LESSON;
    }
}
