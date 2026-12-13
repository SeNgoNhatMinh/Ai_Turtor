package com.ragapi.harness.turn;

import com.ragapi.harness.behavior.plan.StudentLearningContext;
import lombok.Builder;

/**
 * Everything the tutor turn already knows when the planner runs (TutorQueryTurn after routing,
 * learner context and strategy choice). Null fields mean "not known".
 *
 * @param turnId               the AI trace id of this turn
 * @param question             the student's message as asked
 * @param scopedQuestion       the course reading the scope gate made, or null
 * @param teachingMode         the routed sub-intent (EXPLAIN_CONCEPT, LESSON_TEACH, LESSON_DEEP_PATH,
 *                             LEARNING_PATH, EXAM_PRACTICE…)
 * @param sessionPhase         tutor session phase (TEACH, PRACTICE…), or null
 * @param sessionTopic         tutor session topic, or null
 * @param persistTurn          false for the multiple-choice "check my answer" turn
 * @param guidedLesson         the student opened a guided lesson
 * @param finishedWorkReview   the student submitted a finished guided exercise and quiz
 * @param understandingRemediation the student asked to re-learn after a wrong check answer
 * @param remediationError     the wrong answer that remediation points at
 *                             ({@link LearnerTurnStateService#resolveObservedError}), or null
 * @param remediationConcept   the remediation's learning objective, or null
 * @param learningPath         the turn returns a learning path (no lesson is written)
 * @param topiclessStudyStart  "I want to study" with no topic
 * @param provenance           an improve-plan or source-backed intent drives the turn
 * @param followUp             the scope model read the message as a follow-up
 * @param standaloneShareable  the previous path's shared-answer gate
 *                             (TutorQueryTurn.isSharedStandaloneQuestion) allowed this turn
 * @param supportLevel         HIGH_SUPPORT, STANDARD or CHALLENGE
 * @param strategyCode         the strategy chosen for this turn, or null
 * @param strategyInstruction  that strategy's prompt block, or null
 * @param learnerState         the conversation's turn state ({@link LearnerTurnStateService#load})
 * @param learningContext      the student's learning context for this question, or null
 */
@Builder
public record TurnPlannerInput(
        String turnId,
        String question,
        String scopedQuestion,
        String teachingMode,
        String sessionPhase,
        String sessionTopic,
        boolean persistTurn,
        boolean guidedLesson,
        boolean finishedWorkReview,
        boolean understandingRemediation,
        ObservedError remediationError,
        String remediationConcept,
        boolean learningPath,
        boolean topiclessStudyStart,
        boolean provenance,
        boolean followUp,
        boolean standaloneShareable,
        String supportLevel,
        String strategyCode,
        String strategyInstruction,
        LearnerTurnState learnerState,
        StudentLearningContext learningContext
) {
    public TurnPlannerInput {
        learnerState = learnerState == null ? LearnerTurnState.initial(null) : learnerState;
    }

    /** The question the answer is built for: the course reading when the scope gate made one. */
    public String askedQuestion() {
        return scopedQuestion == null || scopedQuestion.isBlank() ? question : scopedQuestion;
    }
}
