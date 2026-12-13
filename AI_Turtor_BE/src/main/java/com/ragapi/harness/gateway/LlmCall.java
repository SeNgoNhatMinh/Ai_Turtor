package com.ragapi.harness.gateway;

import com.ragapi.harness.context.PromptSource;

import java.time.Instant;

/**
 * One model call of the turn pipeline.
 *
 * @param operation        telemetry label, e.g. {@code writer.lesson} or {@code verify.lesson}
 * @param source           immutable prompt source, rendered again for every provider attempt
 * @param studentQuestion  the student's question, for output-language enforcement; may be null
 * @param completionTokens output budget for this call; the provider layer caps it by the model's limit
 * @param turnId           the turn's trace id
 * @param stateVersion     learner-state version the turn was planned from
 * @param deadline         no attempt starts after it; null means the provider layer's own deadline
 */
public record LlmCall(
        LlmRole role,
        String operation,
        PromptSource source,
        String studentQuestion,
        int completionTokens,
        String turnId,
        long stateVersion,
        Instant deadline
) {
    public LlmCall {
        if (role == null || source == null) {
            throw new IllegalArgumentException("a model call needs a role and a prompt source");
        }
        operation = operation == null || operation.isBlank() ? role.name().toLowerCase() : operation;
    }
}
