package com.ragapi.service.llm;

import java.util.List;

/**
 * One model call, as logged: identifiers, sizes and outcome only. It never carries prompt or
 * answer text, keys, or student data.
 *
 * @param inputTokens          tokens of the prompt sent, counted by {@code countMethod}
 * @param budgetTokens         the input budget of the provider that answered (or was last tried)
 * @param completionTokens     completion tokens asked for; 0 when the provider's default applied
 * @param reportedInputTokens  the provider's own count, when it reported one
 * @param renderings           times the prompt source was rendered across attempts
 * @param attemptLog           one entry per provider step, e.g. {@code groq-1:oversize-rerender}
 */
public record LlmCallTrace(
        String turnId,
        String role,
        String operation,
        String outcome,
        String provider,
        String model,
        String quotaGroup,
        Integer inputTokens,
        String countMethod,
        Integer budgetTokens,
        Integer completionTokens,
        Integer reportedInputTokens,
        Integer reportedOutputTokens,
        int attempts,
        int renderings,
        long elapsedMs,
        long stateVersion,
        List<String> evidenceIds,
        String evidenceHash,
        List<String> droppedUnitIds,
        List<String> attemptLog
) {
    public LlmCallTrace {
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
        droppedUnitIds = droppedUnitIds == null ? List.of() : List.copyOf(droppedUnitIds);
        attemptLog = attemptLog == null ? List.of() : List.copyOf(attemptLog);
    }
}
