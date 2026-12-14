package com.ragapi.harness.turn;

import java.util.Optional;

/** Storage of learner turn states; its only write is a compare-and-set on the version. */
public interface LearnerTurnStateRepository {

    Optional<LearnerTurnState> find(String conversationId);

    /**
     * Stores {@code next} only if the stored version still equals {@code expectedVersion}
     * (0 = nothing stored yet). Returns false when another writer got there first.
     */
    boolean compareAndSet(String conversationId, long expectedVersion, LearnerTurnState next);
}
