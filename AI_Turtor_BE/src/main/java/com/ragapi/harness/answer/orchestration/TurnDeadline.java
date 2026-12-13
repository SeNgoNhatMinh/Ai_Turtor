package com.ragapi.harness.answer.orchestration;

import org.springframework.core.task.TaskTimeoutException;

import java.time.Duration;
import java.time.Instant;

/**
 * The planned turn's deadline, counted from when preparation began. Every wait and every model call
 * of the turn pipeline uses it, instead of the previous path's six-hour local-fallback wait.
 */
final class TurnDeadline {

    private final long startedNanos;
    private final long deadlineNanos;

    TurnDeadline(long startedNanos, int seconds) {
        this.startedNanos = startedNanos;
        this.deadlineNanos = startedNanos + Duration.ofSeconds(Math.max(1, seconds)).toNanos();
    }

    /** Time left; once the deadline has passed this throws, and the turn ends with the busy reply. */
    Duration remaining() {
        long left = deadlineNanos - System.nanoTime();
        if (left <= 0) {
            throw new TaskTimeoutException("Planned turn deadline exceeded");
        }
        return Duration.ofNanos(left);
    }

    boolean passed() {
        return deadlineNanos - System.nanoTime() <= 0;
    }

    /** The same deadline in wall-clock time, carried by every model call of the turn. */
    Instant instant() {
        return Instant.now().plusNanos(deadlineNanos - System.nanoTime());
    }

    /** The whole budget, measured from the start, for the worker pipeline's own waits. */
    Duration budget() {
        return Duration.ofNanos(deadlineNanos - startedNanos);
    }
}
