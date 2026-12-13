package com.ragapi.harness.answer.generation;

import com.ragapi.harness.context.PromptSource;
import com.ragapi.harness.gateway.LlmCall;
import com.ragapi.harness.gateway.LlmRole;

import java.time.Instant;

/**
 * What every model call of one planned turn carries: the turn id, the learner-state version the
 * turn was planned from, and the deadline after which no call starts.
 */
public record TurnCallContext(String turnId, long stateVersion, Instant deadline) {

    public LlmCall call(LlmRole role, String operation, PromptSource source, String studentQuestion,
                        int completionTokens) {
        return new LlmCall(role, operation, source, studentQuestion, completionTokens, turnId, stateVersion, deadline);
    }

    public boolean expired() {
        return deadline != null && !Instant.now().isBefore(deadline);
    }
}
