package com.ragapi.harness.turn;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Learner turn states in memory, with the same compare-and-set rule as MongoDB: for tests and local runs. */
public class InMemoryLearnerTurnStateRepository implements LearnerTurnStateRepository {

    private final Map<String, LearnerTurnState> states = new ConcurrentHashMap<>();

    @Override
    public Optional<LearnerTurnState> find(String conversationId) {
        return Optional.ofNullable(states.get(conversationId));
    }

    @Override
    public boolean compareAndSet(String conversationId, long expectedVersion, LearnerTurnState next) {
        boolean[] stored = {false};
        states.compute(conversationId, (id, current) -> {
            long currentVersion = current == null ? 0L : current.version();
            if (currentVersion != expectedVersion) {
                return current;
            }
            stored[0] = true;
            return next;
        });
        return stored[0];
    }
}
