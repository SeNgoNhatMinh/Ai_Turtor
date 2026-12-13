package com.ragapi.harness.turn;

import com.ragapi.harness.answer.policy.CourseAnswerRequestPolicyService;
import com.ragapi.harness.util.StudentChatIntentDetector;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Worker 2: plans a tutor turn from rules, before Worker 1 writes. It reads what routing, the
 * learner context and the conversation's turn state already know; it calls no model. Rules, in
 * order: re-learning after a wrong check answer → RETEACH; a submitted attempt → CHECK_ATTEMPT;
 * a lesson, chapter or study start → TEACH_LESSON; a hint or confusion while a question is open
 * → HINT; an answer to the open question → CHECK_ATTEMPT; a summary request → RECAP; confusion
 * that names nothing → ASK_DIAGNOSIS; anything else → EXPLAIN. The long quiz and deep-study
 * topics are planned only when the student (or the practice mode) asks for them.
 */
@Slf4j
@Component
public class TurnPlanner {

    public static final String PLANNED_BY_RULES = "rules";

    private final TutorTurnPipelineSettings settings;
    private final TurnPlanRefiner refiner;

    @Autowired
    public TurnPlanner(TutorTurnPipelineSettings settings, ObjectProvider<TurnPlanRefiner> refiner) {
        this(settings, refiner == null ? null : refiner.getIfAvailable());
    }

    TurnPlanner(TutorTurnPipelineSettings settings, TurnPlanRefiner refiner) {
        this.settings = settings == null ? TutorTurnPipelineSettings.disabled() : settings;
        this.refiner = refiner;
    }

    /** The planner without any model-backed refiner. */
    public static TurnPlanner rulesOnly() {
        return new TurnPlanner(TutorTurnPipelineSettings.disabled(), (TurnPlanRefiner) null);
    }

    public TurnPlan plan(TurnPlannerInput input) {
        if (input == null) {
            throw new IllegalArgumentException("the planner needs the turn's input");
        }
        Decision decision = decide(input);
        TurnPlan plan = build(input, decision);
        if (decision.uncertain() && refiner != null && settings.llmPlannerEnabled()) {
            try {
                Optional<TurnPlan> refined = refiner.refine(input, plan);
                if (refined.isPresent()) {
                    return refined.get();
                }
            } catch (RuntimeException error) {
                log.warn("Turn plan refiner failed; keeping the rule plan: {}", error.getMessage());
            }
        }
        return plan;
    }

    private record Decision(
            TutorAction action,
            List<String> reasons,
            boolean longQuiz,
            boolean exercise,
            boolean deepStudy,
            boolean deepPath,
            boolean uncertain
    ) {
    }

    private static Decision decide(TurnPlannerInput in) {
        String folded = TurnText.fold(in.question());
        LearnerTurnState state = in.learnerState();
        String mode = in.teachingMode() == null ? "" : in.teachingMode().trim().toUpperCase(Locale.ROOT);
        List<String> reasons = new ArrayList<>();
        boolean deepPath = "LESSON_DEEP_PATH".equals(mode) || StudentChatIntentDetector.isLessonDeepPath(in.question());
        boolean deepTeach = StudentChatIntentDetector.isLessonDeepTeach(in.question());
        boolean hintWords = TurnText.hasAny(folded, TurnText.HINT);
        boolean confused = TurnText.hasAny(folded, TurnText.CONFUSION);
        boolean uncertain = false;

        TutorAction action;
        if (in.understandingRemediation()) {
            action = TutorAction.RETEACH;
            reasons.add("remediation");
        } else if (in.finishedWorkReview()) {
            action = TutorAction.CHECK_ATTEMPT;
            reasons.add("finished-work-review");
        } else if (!in.persistTurn()) {
            action = TutorAction.CHECK_ATTEMPT;
            reasons.add("answer-check-turn");
        } else if (deepPath || deepTeach) {
            action = TutorAction.TEACH_LESSON;
            reasons.add(deepPath ? "deep-path" : "deep-teach");
        } else if (in.guidedLesson() || "LESSON_TEACH".equals(mode)
                || StudentChatIntentDetector.isLessonStart(in.question()) || TurnText.asksChapterStudy(folded)) {
            action = TutorAction.TEACH_LESSON;
            reasons.add(in.guidedLesson() ? "guided-lesson" : "lesson-start");
        } else if (in.learningPath() || in.topiclessStudyStart() || "LEARNING_PATH".equals(mode)) {
            action = TutorAction.TEACH_LESSON;
            reasons.add(in.topiclessStudyStart() ? "study-start" : "learning-path");
        } else if (state.hasPending() && (hintWords || confused)) {
            action = TutorAction.HINT;
            reasons.add(hintWords ? "hint-request" : "confused-on-pending");
        } else if (state.hasPending() && TurnText.looksLikeAttempt(folded)) {
            action = TutorAction.CHECK_ATTEMPT;
            reasons.add("attempt-on-pending");
        } else if (TurnText.hasAny(folded, TurnText.RECAP)) {
            action = TutorAction.RECAP;
            reasons.add("recap-request");
        } else if (confused && !TurnText.namesAConcept(folded)) {
            action = TutorAction.ASK_DIAGNOSIS;
            reasons.add("vague-confusion");
        } else {
            action = TutorAction.EXPLAIN;
            if (hintWords) {
                reasons.add("hint-without-pending");
                uncertain = true;
            } else if (confused) {
                reasons.add("confusion-names-concept");
                uncertain = true;
            } else {
                reasons.add("default-explain");
            }
        }

        boolean explainsOrTeaches = action == TutorAction.EXPLAIN || action == TutorAction.TEACH_LESSON;
        boolean practiceWords = TurnText.asksPractice(folded);
        boolean practiceMode = "EXAM_PRACTICE".equals(mode) || "PRACTICE".equalsIgnoreCase(in.sessionPhase());
        boolean longQuiz = explainsOrTeaches && !deepPath && (practiceWords || practiceMode);
        if (longQuiz) {
            reasons.add(practiceWords ? "practice-request" : "practice-mode");
        }
        boolean exercise = longQuiz && TurnText.asksExercise(folded);
        boolean deepStudy = explainsOrTeaches
                && (deepPath || deepTeach || TurnText.hasAny(folded, TurnText.DEEP_STUDY));
        if (deepStudy) {
            reasons.add("deep-study-request");
        }
        return new Decision(action, reasons, longQuiz, exercise, deepStudy, deepPath, uncertain);
    }

    private static TurnPlan build(TurnPlannerInput in, Decision decision) {
        LearnerTurnState state = in.learnerState();
        TutorAction action = decision.action();
        List<String> reasons = new ArrayList<>(decision.reasons());

        PendingItem respondsTo = switch (action) {
            case HINT -> state.pendingItem();
            case CHECK_ATTEMPT -> reasons.contains("attempt-on-pending") ? state.pendingItem()
                    : reasons.contains("finished-work-review") ? pendingExercise(state) : null;
            default -> null;
        };
        ObservedError observedError = null;
        if (action == TutorAction.RETEACH) {
            observedError = in.remediationError();
            if (observedError == null && state.lastObservedError() != null) {
                observedError = state.lastObservedError();
                reasons.add("error-from-state");
            } else if (observedError == null) {
                reasons.add("error-unknown");
            }
        }

        String strategyCode = null;
        String strategyInstruction = null;
        if (hasText(in.strategyCode())) {
            if (action.teachesFirst()) {
                strategyCode = in.strategyCode().trim();
                strategyInstruction = in.strategyInstruction();
            } else {
                // A strategy shapes an explanation; crediting a hint or a check to it would skew its evidence.
                reasons.add("strategy-not-for-" + action.name().toLowerCase(Locale.ROOT));
            }
        }

        boolean probeAllowed = action.allowsProbe() && !decision.longQuiz() && !decision.deepPath();
        TurnPlan.AwaitStudent await;
        if (action == TutorAction.HINT) {
            await = respondsTo != null && respondsTo.kind() == PendingItem.Kind.EXERCISE
                    ? TurnPlan.AwaitStudent.TRY_EXERCISE : TurnPlan.AwaitStudent.ANSWER_PROBE;
        } else if (action == TutorAction.ASK_DIAGNOSIS) {
            await = TurnPlan.AwaitStudent.CLARIFY;
        } else if (decision.exercise()) {
            await = TurnPlan.AwaitStudent.TRY_EXERCISE;
        } else if (decision.longQuiz() || probeAllowed) {
            await = TurnPlan.AwaitStudent.ANSWER_PROBE;
        } else {
            await = TurnPlan.AwaitStudent.NONE;
        }

        boolean shareable = SharedAnswerPolicy.shareable(action, in.standaloneShareable(), state, in.learningContext());
        if (!shareable && in.standaloneShareable()) {
            reasons.add("not-shared:learner-state");
        }
        return new TurnPlan(
                in.turnId(),
                action,
                targetConcept(in, action, respondsTo, observedError, state),
                goal(action, state, observedError, decision),
                strategyCode,
                strategyInstruction,
                supportLevel(in.supportLevel()),
                nextStep(action, probeAllowed, decision),
                respondsTo,
                observedError,
                await,
                probeAllowed,
                decision.longQuiz(),
                decision.deepStudy(),
                shareable,
                state.version(),
                PLANNED_BY_RULES,
                reasons);
    }

    private static PendingItem pendingExercise(LearnerTurnState state) {
        PendingItem pending = state.pendingItem();
        return pending != null && pending.kind() == PendingItem.Kind.EXERCISE ? pending : null;
    }

    static String targetConcept(TurnPlannerInput in, TutorAction action, PendingItem respondsTo,
                                ObservedError observedError, LearnerTurnState state) {
        String concept = switch (action) {
            case RETEACH -> firstText(observedError == null ? null : observedError.concept(), in.remediationConcept());
            case HINT -> firstText(respondsTo == null ? null : respondsTo.concept(), state.lastConcept());
            case CHECK_ATTEMPT -> in.finishedWorkReview()
                    ? CourseAnswerRequestPolicyService.reviewConcept(in.question())
                    : firstText(respondsTo == null ? null : respondsTo.concept(), state.lastConcept());
            case ASK_DIAGNOSIS, RECAP -> firstText(state.lastConcept(), in.sessionTopic());
            case TEACH_LESSON -> firstText(lessonTitle(in.question()), in.sessionTopic(), in.askedQuestion());
            case EXPLAIN -> in.askedQuestion();
        };
        return TurnText.clip(concept, 160);
    }

    /** "Bắt đầu bài 2: Khóa chính" → "Khóa chính". */
    private static String lessonTitle(String question) {
        if (question == null) {
            return null;
        }
        int colon = question.indexOf(':');
        return colon < 0 || colon == question.length() - 1 ? null : question.substring(colon + 1);
    }

    private static String goal(TutorAction action, LearnerTurnState state, ObservedError error, Decision decision) {
        return switch (action) {
            case EXPLAIN -> decision.longQuiz()
                    ? "Explain the concept from the course material, then give the practice the student asked for."
                    : "Answer the student's question from the course material so they can explain it in their own words.";
            case HINT -> "Give hint " + (state.hintLevel() + 1) + " toward the open question: one step forward, "
                    + "without revealing its answer or which option is correct.";
            case CHECK_ATTEMPT -> "Judge the student's attempt against the course material: say what is right, "
                    + "what is wrong and why.";
            case RETEACH -> error != null && hasText(error.selectedOption()) && hasText(error.correctOption())
                    ? "Teach the concept again, aimed at why \"" + error.selectedOption() + "\" is wrong and \""
                    + error.correctOption() + "\" is right, using the course material."
                    : "Teach the concept the student got wrong again, from a different angle, using the course material.";
            case ASK_DIAGNOSIS -> "Ask one short question to find which part the student does not understand; "
                    + "do not teach a lesson yet.";
            case RECAP -> "Summarize the key points covered so far, from the course material.";
            case TEACH_LESSON -> decision.deepPath()
                    ? "Offer deeper angles of the current lesson that the course material covers."
                    : "Teach the selected lesson step by step from the course material.";
        };
    }

    private static String nextStep(TutorAction action, boolean probeAllowed, Decision decision) {
        if (decision.exercise()) {
            return "Let the student try the exercise, then check the attempt.";
        }
        if (decision.longQuiz()) {
            return "Let the student answer the quiz, then go over the wrong answers.";
        }
        return switch (action) {
            case EXPLAIN -> probeAllowed ? "End with one short check question on the main point."
                    : "Suggest the next related concept.";
            case HINT -> "Wait for the student's next attempt.";
            case CHECK_ATTEMPT -> "If the attempt is wrong, offer a hint or a short re-explanation; if right, move on.";
            case RETEACH -> "Re-check with one short probe on the same concept.";
            case ASK_DIAGNOSIS -> "Teach the part the student names.";
            case RECAP -> "Suggest what to study next.";
            case TEACH_LESSON -> decision.deepPath() ? "Let the student pick one angle to study."
                    : "Check understanding with one short probe, then continue the lesson.";
        };
    }

    /** HIGH_SUPPORT → HIGH, CHALLENGE → LOW, anything else → MEDIUM. */
    static String supportLevel(String level) {
        if (level == null) {
            return "MEDIUM";
        }
        return switch (level.trim().toUpperCase(Locale.ROOT)) {
            case "HIGH_SUPPORT", "HIGH" -> "HIGH";
            case "CHALLENGE", "LOW" -> "LOW";
            default -> "MEDIUM";
        };
    }

    private static String firstText(String... values) {
        for (String value : values) {
            if (hasText(value)) {
                return value;
            }
        }
        return null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
