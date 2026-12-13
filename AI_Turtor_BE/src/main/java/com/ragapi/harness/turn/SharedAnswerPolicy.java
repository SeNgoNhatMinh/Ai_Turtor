package com.ragapi.harness.turn;

import com.ragapi.harness.behavior.plan.StudentLearningContext;

/**
 * Whether a planned turn's answer may be read from and stored to the shared answer cache. It may
 * only when it depends on the question and the material alone: an explanation or lesson, for a
 * turn the previous shared-answer gate already allowed, with nothing open in the conversation
 * (no pending question, no wrong answer to re-teach) and no learner-specific context.
 */
public final class SharedAnswerPolicy {

    private SharedAnswerPolicy() {
    }

    public static boolean shareable(
            TutorAction action,
            boolean standaloneShareable,
            LearnerTurnState state,
            StudentLearningContext learningContext
    ) {
        return standaloneShareable
                && (action == TutorAction.EXPLAIN || action == TutorAction.TEACH_LESSON)
                && (state == null || (!state.hasPending() && state.lastObservedError() == null))
                && (learningContext == null || !learningContext.hasPersonalization());
    }
}
