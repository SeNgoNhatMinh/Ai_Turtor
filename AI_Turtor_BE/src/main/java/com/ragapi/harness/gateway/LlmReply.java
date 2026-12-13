package com.ragapi.harness.gateway;

import com.ragapi.harness.context.CompiledPrompt;

/**
 * The answer of one model call and what produced it.
 *
 * @param prompt       the rendering actually sent to the provider that answered
 * @param attempts     provider attempts made, the successful one included
 * @param inputTokens  provider-reported input tokens, or null when not reported
 * @param outputTokens provider-reported output tokens, or null when not reported
 */
public record LlmReply(
        String text,
        String provider,
        String model,
        String quotaGroup,
        CompiledPrompt prompt,
        int attempts,
        Integer inputTokens,
        Integer outputTokens,
        long elapsedMs
) {
    public boolean hasText() {
        return text != null && !text.isBlank();
    }
}
