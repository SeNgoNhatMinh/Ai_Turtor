package com.ragapi.harness.turn;

import java.util.List;

/**
 * The plan for one tutor turn, made before Worker 1 writes. Worker 1 receives it as a protected
 * part of its context; the quality gate checks the answer against it.
 *
 * @param turnId              id of this turn (the AI trace id), used for idempotent state writes
 * @param action              what the turn does
 * @param targetConcept       concept or topic the turn is about, when known
 * @param goal                one sentence the answer must achieve
 * @param strategyCode        approved teaching strategy code, or null
 * @param strategyInstruction the strategy's prompt block, or null
 * @param supportLevel        LOW, MEDIUM or HIGH
 * @param nextStep            what the tutor proposes after this turn
 * @param respondsTo          the pending item this turn answers (HINT, CHECK_ATTEMPT), or null
 * @param observedError       the wrong answer RETEACH aims at, or null
 * @param awaitStudent        what the turn leaves the student to do
 * @param probeAllowed        Worker 1 may end with one short probe, checked with the lesson
 * @param longQuizRequested   the student or the mode asked for a quiz: only then Worker 2's quiz runs
 * @param deepStudyRequested  only then deep-study topics are added
 * @param shareable           the answer depends only on the question and the material (no pending
 *                            item, observed error or learner-specific misconception), so it may be
 *                            read from and stored to the shared answer cache
 * @param baseStateVersion    learner-state version the plan was built from
 * @param plannedBy           "rules" or "rules+llm"
 * @param reasons             short rule ids, for telemetry
 */
public record TurnPlan(
        String turnId,
        TutorAction action,
        String targetConcept,
        String goal,
        String strategyCode,
        String strategyInstruction,
        String supportLevel,
        String nextStep,
        PendingItem respondsTo,
        ObservedError observedError,
        AwaitStudent awaitStudent,
        boolean probeAllowed,
        boolean longQuizRequested,
        boolean deepStudyRequested,
        boolean shareable,
        long baseStateVersion,
        String plannedBy,
        List<String> reasons
) {
    public enum AwaitStudent { NONE, ANSWER_PROBE, TRY_EXERCISE, CLARIFY }

    public TurnPlan {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
        awaitStudent = awaitStudent == null ? AwaitStudent.NONE : awaitStudent;
        probeAllowed = probeAllowed && action != null && action.allowsProbe();
        shareable = shareable && respondsTo == null && observedError == null
                && (action == TutorAction.EXPLAIN || action == TutorAction.TEACH_LESSON);
    }

    public boolean hasStrategy() {
        return strategyInstruction != null && !strategyInstruction.isBlank();
    }
}
