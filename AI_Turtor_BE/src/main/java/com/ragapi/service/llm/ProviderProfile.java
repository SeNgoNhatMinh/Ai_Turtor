package com.ragapi.service.llm;

import com.ragapi.harness.context.PromptBudget;
import com.ragapi.harness.context.TokenCounter;

/**
 * What one provider slot can take. Four different limits, kept apart:
 * {@code appInputLimitTokens} is this application's own input ceiling, {@code contextWindowTokens}
 * the model's window (input and output together), {@code completionLimitTokens} the model's
 * output ceiling, and {@code tpm}/{@code rpm} the per-minute quota of its group. Zero means unknown.
 */
public record ProviderProfile(
        String providerId,
        String family,
        String model,
        int appInputLimitTokens,
        int contextWindowTokens,
        int completionLimitTokens,
        int tpm,
        int rpm,
        String quotaGroup,
        TokenCounter counter
) {

    /** Room kept between a computed limit and the provider's real one. */
    public static final int LIMIT_MARGIN_TOKENS = 64;

    /** Completion sizes a model is built for: a call asks for the next size up. */
    private static final int[] COMPLETION_SIZES = {
            256, 512, 768, 1024, 1280, 1536, 2048, 3072, 4096, 6144, 8192, 16384, 32768, 65536
    };

    public ProviderProfile {
        counter = counter == null ? TokenCounter.charRatio(PromptBudget.LEGACY_CHARS_PER_TOKEN) : counter;
        appInputLimitTokens = Math.max(1, appInputLimitTokens);
        contextWindowTokens = Math.max(0, contextWindowTokens);
        completionLimitTokens = Math.max(0, completionLimitTokens);
        tpm = Math.max(0, tpm);
        rpm = Math.max(0, rpm);
    }

    /**
     * Completion tokens one call asks this provider for: the request, lowered to the role
     * ceiling, the global ceiling and the model's limit, then rounded up to a built size within them.
     */
    public int completionTokens(int requested, Integer roleCeiling, int globalMaxOutputTokens) {
        int cap = Math.max(128, globalMaxOutputTokens);
        if (completionLimitTokens > 0) {
            cap = Math.min(cap, completionLimitTokens);
        }
        if (roleCeiling != null && roleCeiling > 0) {
            cap = Math.min(cap, Math.max(128, roleCeiling));
        }
        int wanted = requested > 0 ? Math.min(requested, cap) : cap;
        for (int size : COMPLETION_SIZES) {
            if (size >= wanted) {
                return Math.min(size, cap);
            }
        }
        return cap;
    }

    /**
     * Input tokens one attempt may send while asking for {@code completionTokens}: the
     * application ceiling, lowered by the context window and by the per-minute quota (a single
     * request must fit the minute), with a margin when tokens are only estimated. Zero or less
     * means no prompt fits.
     */
    public int inputBudgetTokens(int completionTokens) {
        int budget = appInputLimitTokens;
        if (contextWindowTokens > 0) {
            budget = Math.min(budget, contextWindowTokens - completionTokens - LIMIT_MARGIN_TOKENS);
        }
        if (tpm > 0) {
            budget = Math.min(budget, tpm - completionTokens - LIMIT_MARGIN_TOKENS);
        }
        if (!counter.exact() && budget > 0) {
            budget -= Math.max(LIMIT_MARGIN_TOKENS, budget * 3 / 100);
        }
        return budget;
    }
}
