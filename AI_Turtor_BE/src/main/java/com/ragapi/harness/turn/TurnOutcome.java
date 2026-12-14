package com.ragapi.harness.turn;

import com.ragapi.dto.UnderstandingCheckPayload;
import com.ragapi.harness.util.UnderstandingCheckExtractor;
import com.ragapi.harness.util.GuidedPracticeGuard;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * What one turn did, written to the learner state once the answer is saved.
 *
 * @param baseStateVersion       {@code plan.baseStateVersion()}
 * @param plannedAt              when the plan was made; orders turns planned from the same version
 * @param delivered              a usable answer reached the student (not unavailable, not a refusal)
 * @param assistantMessageId     the saved assistant message, or null when the turn was not persisted
 * @param askedItems             questions the delivered answer asks, in order
 * @param resolvedItemId         the pending item this turn closed (a checked attempt), or null
 * @param consumedErrorAttemptId the observed error this turn re-taught, or null
 * @param strategy               the strategy's four states for this answer, or null
 */
public record TurnOutcome(
        String conversationId,
        String turnId,
        long baseStateVersion,
        Instant plannedAt,
        TutorAction action,
        String concept,
        boolean delivered,
        String assistantMessageId,
        List<AskedItem> askedItems,
        String resolvedItemId,
        String consumedErrorAttemptId,
        StrategyTrace strategy
) {
    /** One question an answer asks; {@code itemIndex} is 1-based, in the order the student sees. */
    public record AskedItem(PendingItem.Kind kind, int itemIndex, String concept) {
    }

    public TurnOutcome {
        askedItems = askedItems == null ? List.of() : List.copyOf(askedItems);
    }

    /**
     * The outcome of a planned turn whose answer was saved.
     *
     * @param deliveredAnswer the markdown the student received; its understanding-check items become
     *                        the open items (probe, or quiz items when the long quiz ran)
     */
    public static TurnOutcome of(
            TurnPlan plan,
            Instant plannedAt,
            String conversationId,
            String assistantMessageId,
            boolean delivered,
            String deliveredAnswer,
            StrategyTrace strategy
    ) {
        if (plan == null) {
            throw new IllegalArgumentException("an outcome needs the turn plan");
        }
        return new TurnOutcome(
                conversationId,
                plan.turnId(),
                plan.baseStateVersion(),
                plannedAt,
                plan.action(),
                plan.targetConcept(),
                delivered,
                assistantMessageId,
                delivered ? askedItemsOf(deliveredAnswer, plan) : List.of(),
                delivered && plan.action() == TutorAction.CHECK_ATTEMPT && plan.respondsTo() != null
                        ? plan.respondsTo().itemId() : null,
                delivered && plan.action() == TutorAction.RETEACH && plan.observedError() != null
                        ? plan.observedError().attemptId() : null,
                strategy);
    }

    /** Understanding-check items of the delivered answer; a guided exercise when the turn set one and asked nothing else. */
    static List<AskedItem> askedItemsOf(String answer, TurnPlan plan) {
        List<AskedItem> items = new ArrayList<>();
        if (answer == null || answer.isBlank()) {
            return items;
        }
        PendingItem.Kind kind = plan.longQuizRequested() ? PendingItem.Kind.QUIZ_ITEM : PendingItem.Kind.PROBE;
        List<UnderstandingCheckPayload> checks = UnderstandingCheckExtractor.extractAll(answer);
        for (int i = 0; i < checks.size(); i++) {
            UnderstandingCheckPayload check = checks.get(i);
            if (check == null) {
                continue;
            }
            items.add(new AskedItem(kind, i + 1, TurnText.clip(check.getQuestion(), 160)));
        }
        // The plan may request an exercise that generation or grounding later drops.
        // Only a delivered, usable exercise can become a pending learner item.
        if (items.isEmpty() && plan.awaitStudent() == TurnPlan.AwaitStudent.TRY_EXERCISE
                && GuidedPracticeGuard.hasUsablePractice(answer)) {
            items.add(new AskedItem(PendingItem.Kind.EXERCISE, 1, plan.targetConcept()));
        }
        return items;
    }
}
