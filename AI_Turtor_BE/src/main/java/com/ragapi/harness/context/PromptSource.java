package com.ragapi.harness.context;

import com.ragapi.harness.util.PromptTokenBudget;

import java.util.List;

/**
 * Where a provider attempt gets its prompt. The source is immutable; each attempt renders it for
 * its own budget, so one provider's shrink is never sent to the next provider.
 */
public interface PromptSource {

    String purpose();

    CompiledPrompt render(PromptBudget budget);

    static PromptSource of(ContextPack pack) {
        return new PromptSource() {
            @Override
            public String purpose() {
                return pack.purpose();
            }

            @Override
            public CompiledPrompt render(PromptBudget budget) {
                return ContextCompiler.compile(pack, budget);
            }
        };
    }

    /** A prompt that is sent whole or not at all, such as a verifier prompt. */
    static PromptSource exact(String purpose, String text) {
        String prompt = text == null ? "" : text;
        return new PromptSource() {
            @Override
            public String purpose() {
                return purpose;
            }

            @Override
            public CompiledPrompt render(PromptBudget budget) {
                int tokens = budget.counter().count(prompt);
                if (tokens > budget.maxInputTokens()) {
                    throw new ContextOverflowException(purpose, tokens, budget.maxInputTokens(), List.of("whole"));
                }
                return new CompiledPrompt(purpose, prompt, tokens, budget.counter().method(),
                        budget.maxInputTokens(), List.of("whole"), List.of(), List.of(), null);
            }
        };
    }

    /** A prompt built as one string by the previous path, fitted again from the original on every render. */
    static PromptSource legacy(String purpose, String text) {
        String original = text == null ? "" : text;
        return new PromptSource() {
            @Override
            public String purpose() {
                return purpose;
            }

            @Override
            public CompiledPrompt render(PromptBudget budget) {
                String fitted = original;
                int tokens = budget.counter().count(fitted);
                for (int charsPerToken = 3; tokens > budget.maxInputTokens() && charsPerToken >= 1; charsPerToken--) {
                    fitted = PromptTokenBudget.fit(original, budget.maxInputTokens(), charsPerToken);
                    tokens = budget.counter().count(fitted);
                }
                if (tokens > budget.maxInputTokens()) {
                    throw new ContextOverflowException(purpose, tokens, budget.maxInputTokens(), List.of("whole"));
                }
                return new CompiledPrompt(purpose, fitted, tokens, budget.counter().method(),
                        budget.maxInputTokens(), List.of("whole"),
                        fitted.equals(original) ? List.of() : List.of("legacy-fit"), List.of(), null);
            }
        };
    }
}
