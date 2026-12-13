package com.ragapi.harness.context;

/**
 * Input tokens one provider attempt may send, and how they are counted.
 *
 * @param maxInputTokens the application's input ceiling for that provider, never above its
 *                       context window minus the completion budget
 */
public record PromptBudget(int maxInputTokens, TokenCounter counter) {

    /** The previous default: 5000 tokens, 3 characters per token. */
    public static final int LEGACY_MAX_INPUT_TOKENS = 5000;
    public static final double LEGACY_CHARS_PER_TOKEN = 3.0;

    public PromptBudget {
        if (maxInputTokens <= 0) {
            throw new IllegalArgumentException("prompt budget must be positive");
        }
        counter = counter == null ? TokenCounter.charRatio(LEGACY_CHARS_PER_TOKEN) : counter;
    }

    public static PromptBudget legacyDefault() {
        return new PromptBudget(LEGACY_MAX_INPUT_TOKENS, TokenCounter.charRatio(LEGACY_CHARS_PER_TOKEN));
    }

    public PromptBudget withMaxInputTokens(int tokens) {
        return new PromptBudget(tokens, counter);
    }
}
