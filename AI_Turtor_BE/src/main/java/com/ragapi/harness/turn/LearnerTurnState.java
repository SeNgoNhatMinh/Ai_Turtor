package com.ragapi.harness.turn;

import java.time.Instant;
import java.util.List;

/**
 * What the tutor knows about the learner's progress in one conversation, between turns. Every
 * write raises {@code version}; writers compare-and-set on it, so concurrent turns never lose an
 * update, and a retried turn or answer (same turn id or attempt id) is applied once.
 *
 * @param conversationId       the conversation; null before the first message is saved
 * @param version              raised by every write; 0 when nothing was stored yet
 * @param lastTurnId           the newest turn applied
 * @param lastTurnBaseVersion  version the newest applied turn was planned from
 * @param lastTurnPlannedAt    when the newest applied turn was planned, to order turns planned from the same version
 * @param lastAction           action of the newest applied turn
 * @param lastConcept          concept the newest turn was about, when known
 * @param openItems            questions the newest asking message left open, first is the pending one
 * @param openItemsAskedAtTurn {@code turnCount} when those questions were asked
 * @param lastObservedError    the latest wrong answer not yet re-taught, or null
 * @param lastObservedErrorAtTurn {@code turnCount} when that error was recorded
 * @param hintLevel            hints already given for the pending item
 * @param turnCount            applied turns
 * @param appliedTurnIds       latest applied turn ids, bounded, for idempotency
 * @param appliedAttemptIds    latest recorded answer attempt ids, bounded, for idempotency
 */
public record LearnerTurnState(
        String conversationId,
        long version,
        String lastTurnId,
        long lastTurnBaseVersion,
        Instant lastTurnPlannedAt,
        TutorAction lastAction,
        String lastConcept,
        List<PendingItem> openItems,
        int openItemsAskedAtTurn,
        ObservedError lastObservedError,
        int lastObservedErrorAtTurn,
        int hintLevel,
        int turnCount,
        List<String> appliedTurnIds,
        List<String> appliedAttemptIds,
        Instant updatedAt
) {
    public LearnerTurnState {
        openItems = openItems == null ? List.of() : List.copyOf(openItems);
        appliedTurnIds = appliedTurnIds == null ? List.of() : List.copyOf(appliedTurnIds);
        appliedAttemptIds = appliedAttemptIds == null ? List.of() : List.copyOf(appliedAttemptIds);
        hintLevel = Math.max(0, hintLevel);
    }

    /** Nothing stored yet: version 0, nothing pending. */
    public static LearnerTurnState initial(String conversationId) {
        return new LearnerTurnState(conversationId, 0L, null, 0L, null, null, null, List.of(), 0, null, 0, 0, 0,
                List.of(), List.of(), null);
    }

    /** The question the student is expected to answer next, or null. */
    public PendingItem pendingItem() {
        return openItems.isEmpty() ? null : openItems.get(0);
    }

    public boolean hasPending() {
        return !openItems.isEmpty();
    }
}
