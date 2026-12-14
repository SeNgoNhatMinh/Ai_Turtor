package com.ragapi.harness.turn;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The learner-state rules, free of storage: the store compare-and-sets whatever these return.
 *
 * <ul>
 *   <li>A turn id or attempt id already recorded changes nothing (a retry).</li>
 *   <li>A turn planned before the newest applied turn records its id and nothing else, so an
 *       out-of-order completion never brings back an older pending item or action.</li>
 *   <li>An answer closes an open item only when message and item index match.</li>
 * </ul>
 */
final class TurnStateTransitions {

    static final int MAX_TURN_IDS = 20;
    static final int MAX_ATTEMPT_IDS = 50;
    /** Open questions stop counting as pending once the conversation has moved this many turns past them. */
    static final int PENDING_TTL_TURNS = 3;
    /** A wrong answer nobody re-taught stops counting after this many turns. */
    static final int ERROR_TTL_TURNS = 3;

    record Transition(TurnStateWrite.Status status, LearnerTurnState next) {
    }

    private TurnStateTransitions() {
    }

    static Transition applyTurn(LearnerTurnState current, TurnOutcome outcome, Instant now) {
        if (current.appliedTurnIds().contains(outcome.turnId())) {
            return new Transition(TurnStateWrite.Status.DUPLICATE, current);
        }
        long nextVersion = current.version() + 1;
        List<String> turnIds = appendBounded(current.appliedTurnIds(), outcome.turnId(), MAX_TURN_IDS);
        if (!outcome.delivered() || isOlderThanApplied(current, outcome)) {
            // Keep the id so a retry stays a no-op; keep everything the newer (or delivered) turn set.
            LearnerTurnState recorded = new LearnerTurnState(conversationIdOf(current, outcome), nextVersion,
                    current.lastTurnId(), current.lastTurnBaseVersion(), current.lastTurnPlannedAt(),
                    current.lastAction(), current.lastConcept(), current.openItems(), current.openItemsAskedAtTurn(),
                    current.lastObservedError(), current.lastObservedErrorAtTurn(), current.hintLevel(),
                    current.turnCount(), turnIds, current.appliedAttemptIds(), now);
            return new Transition(outcome.delivered() ? TurnStateWrite.Status.STALE : TurnStateWrite.Status.APPLIED,
                    recorded);
        }
        int turnCount = current.turnCount() + 1;
        List<PendingItem> openItems = current.openItems();
        int askedAtTurn = current.openItemsAskedAtTurn();
        int hintLevel = current.hintLevel();
        ObservedError error = current.lastObservedError();
        int errorAt = current.lastObservedErrorAtTurn();
        String concept = TurnText.clip(outcome.concept(), 160);

        if (outcome.resolvedItemId() != null) {
            boolean head = current.pendingItem() != null && outcome.resolvedItemId().equals(current.pendingItem().itemId());
            openItems = without(openItems, outcome.resolvedItemId());
            if (head) {
                hintLevel = 0;
            }
        }
        if (!outcome.askedItems().isEmpty() && hasText(outcome.assistantMessageId())) {
            List<PendingItem> asked = new ArrayList<>();
            for (TurnOutcome.AskedItem item : outcome.askedItems()) {
                asked.add(new PendingItem(item.kind(),
                        PendingItem.itemId(outcome.assistantMessageId(), item.itemIndex()),
                        outcome.assistantMessageId(), item.itemIndex(),
                        TurnText.clip(item.concept() == null ? concept : item.concept(), 160), nextVersion));
            }
            openItems = asked;
            askedAtTurn = turnCount;
            hintLevel = 0;
        } else if (outcome.action() == TutorAction.HINT) {
            hintLevel = hintLevel + 1;
        }
        if (error != null && outcome.consumedErrorAttemptId() != null
                && outcome.consumedErrorAttemptId().equals(error.attemptId())) {
            error = null;
            errorAt = 0;
        }
        if (!openItems.isEmpty() && turnCount - askedAtTurn >= PENDING_TTL_TURNS) {
            openItems = List.of();
            hintLevel = 0;
        }
        if (error != null && turnCount - errorAt >= ERROR_TTL_TURNS) {
            error = null;
            errorAt = 0;
        }
        LearnerTurnState next = new LearnerTurnState(conversationIdOf(current, outcome), nextVersion,
                outcome.turnId(), outcome.baseStateVersion(), outcome.plannedAt(), outcome.action(),
                concept == null ? current.lastConcept() : concept, openItems, askedAtTurn, error, errorAt,
                hintLevel, turnCount, turnIds, current.appliedAttemptIds(), now);
        return new Transition(TurnStateWrite.Status.APPLIED, next);
    }

    static Transition recordAnswer(LearnerTurnState current, AnswerEvent event, Instant now) {
        if (event.attemptId() != null && current.appliedAttemptIds().contains(event.attemptId())) {
            return new Transition(TurnStateWrite.Status.DUPLICATE, current);
        }
        String itemId = PendingItem.itemId(event.messageId(), event.itemIndex());
        boolean head = current.pendingItem() != null && itemId.equals(current.pendingItem().itemId());
        List<PendingItem> openItems = without(current.openItems(), itemId);
        int hintLevel = head ? 0 : current.hintLevel();
        ObservedError error = current.lastObservedError();
        int errorAt = current.lastObservedErrorAtTurn();
        if (!event.correct()) {
            error = new ObservedError(event.attemptId(), event.messageId(), event.itemIndex(), event.selectedKey(),
                    event.correctKey(), TurnText.clip(event.selectedOption(), 240),
                    TurnText.clip(event.correctOption(), 240), TurnText.clip(event.concept(), 160));
            errorAt = current.turnCount();
        } else if (error != null && Objects.equals(error.messageId(), event.messageId())
                && error.itemIndex() == event.itemIndex()) {
            error = null;
            errorAt = 0;
        }
        List<String> attemptIds = event.attemptId() == null ? current.appliedAttemptIds()
                : appendBounded(current.appliedAttemptIds(), event.attemptId(), MAX_ATTEMPT_IDS);
        String conversationId = current.conversationId() == null ? event.conversationId() : current.conversationId();
        LearnerTurnState next = new LearnerTurnState(conversationId, current.version() + 1,
                current.lastTurnId(), current.lastTurnBaseVersion(), current.lastTurnPlannedAt(), current.lastAction(),
                current.lastConcept(), openItems, current.openItemsAskedAtTurn(), error, errorAt, hintLevel,
                current.turnCount(), current.appliedTurnIds(), attemptIds, now);
        return new Transition(TurnStateWrite.Status.APPLIED, next);
    }

    /** Planned from an older version than the newest applied turn, or from the same version but earlier. */
    static boolean isOlderThanApplied(LearnerTurnState current, TurnOutcome outcome) {
        if (current.lastTurnId() == null) {
            return false;
        }
        if (outcome.baseStateVersion() != current.lastTurnBaseVersion()) {
            return outcome.baseStateVersion() < current.lastTurnBaseVersion();
        }
        Instant mine = outcome.plannedAt();
        Instant theirs = current.lastTurnPlannedAt();
        return mine != null && theirs != null && mine.isBefore(theirs);
    }

    private static String conversationIdOf(LearnerTurnState current, TurnOutcome outcome) {
        return current.conversationId() == null ? outcome.conversationId() : current.conversationId();
    }

    private static List<PendingItem> without(List<PendingItem> items, String itemId) {
        List<PendingItem> kept = new ArrayList<>();
        for (PendingItem item : items) {
            if (!itemId.equals(item.itemId())) {
                kept.add(item);
            }
        }
        return kept.size() == items.size() ? items : kept;
    }

    static List<String> appendBounded(List<String> values, String value, int max) {
        List<String> next = new ArrayList<>(values);
        next.add(value);
        return next.size() <= max ? next : next.subList(next.size() - max, next.size());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
