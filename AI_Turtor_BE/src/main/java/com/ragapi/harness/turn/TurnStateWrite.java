package com.ragapi.harness.turn;

/** The result of one learner-state write; the chat never fails because of it. */
public record TurnStateWrite(Status status, LearnerTurnState state) {

    public enum Status {
        /** The change was stored. */
        APPLIED,
        /** The same turn id or attempt id was already stored: nothing changed. */
        DUPLICATE,
        /** A newer turn was already applied: only the turn id was recorded, nothing regressed. */
        STALE,
        /** Other writers kept winning the compare-and-set: nothing stored. */
        CONFLICT,
        /** Missing conversation or turn id: nothing to store. */
        SKIPPED,
        /** The turn pipeline is switched off. */
        DISABLED,
        /** The store failed; logged, nothing stored. */
        FAILED
    }

    public boolean stored() {
        return status == Status.APPLIED || status == Status.STALE;
    }
}
