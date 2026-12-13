package com.ragapi.service.llm;

import com.ragapi.harness.gateway.LlmRole;

import java.util.Locale;
import java.util.Map;

/**
 * Limits of the provider layer, read from configuration. A value nobody configured stays
 * unknown (0 or null): it is never filled in with an optimistic guess.
 *
 * <p>Keys (environment variables work through Spring's relaxed binding):
 * <ul>
 *   <li>{@code llm.profiles.<providerId or model key>.app-input-limit-tokens | context-window-tokens |
 *       completion-limit-tokens}: profile overrides, provider id first</li>
 *   <li>{@code llm.quota.groups.<providerId>}: the quota group of a provider; by default
 *       {@code <family>:<model>}, shared by every key of that family and model</li>
 *   <li>{@code llm.quota.limits.<group key or family:model key>.tpm | rpm}</li>
 *   <li>{@code llm.completion-budgets.<role>}: a per-role ceiling on completion tokens</li>
 * </ul>
 * A key is the value in lower case with every run of other characters than a-z and 0-9 turned
 * into "-": {@code groq:openai/gpt-oss-120b} is {@code groq-openai-gpt-oss-120b}.
 */
public final class LlmLimitSettings {

    @FunctionalInterface
    public interface Lookup {
        String get(String key);
    }

    private final int maxInputTokens;
    private final double charsPerToken;
    private final int maxOutputTokens;
    private final int ollamaNumCtx;
    private final int ollamaNumPredict;
    private final Lookup lookup;

    public LlmLimitSettings(
            int maxInputTokens,
            double charsPerToken,
            int maxOutputTokens,
            int ollamaNumCtx,
            int ollamaNumPredict,
            Lookup lookup
    ) {
        this.maxInputTokens = Math.max(256, maxInputTokens);
        this.charsPerToken = charsPerToken > 0 ? charsPerToken : 3.0d;
        this.maxOutputTokens = Math.max(128, maxOutputTokens);
        this.ollamaNumCtx = Math.max(0, ollamaNumCtx);
        this.ollamaNumPredict = Math.max(0, ollamaNumPredict);
        this.lookup = lookup == null ? key -> null : lookup;
    }

    /** The application defaults with nothing else configured. */
    public static LlmLimitSettings defaults() {
        return new LlmLimitSettings(5000, 3.0d, 2048, 4096, 768, key -> null);
    }

    public static LlmLimitSettings of(Map<String, String> properties) {
        Map<String, String> copy = properties == null ? Map.of() : Map.copyOf(properties);
        return new LlmLimitSettings(5000, 3.0d, 2048, 4096, 768, copy::get);
    }

    public LlmLimitSettings withLookup(Lookup other) {
        return new LlmLimitSettings(maxInputTokens, charsPerToken, maxOutputTokens, ollamaNumCtx, ollamaNumPredict, other);
    }

    public int maxInputTokens() {
        return maxInputTokens;
    }

    public double charsPerToken() {
        return charsPerToken;
    }

    public int maxOutputTokens() {
        return maxOutputTokens;
    }

    public int ollamaNumCtx() {
        return ollamaNumCtx;
    }

    public int ollamaNumPredict() {
        return ollamaNumPredict;
    }

    /** A configured quota group for this provider, or null for the default. */
    public String quotaGroupOverride(String providerId) {
        String value = lookup.get("llm.quota.groups." + providerId);
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * The per-minute limits of a group: the group's own keys first, then the family and model's.
     * Unknown limits are {@link QuotaLedger.Limit#UNKNOWN}: tracked, not enforced.
     */
    public QuotaLedger.Limit quotaLimit(String group, String family, String model) {
        String own = "llm.quota.limits." + key(group);
        String shared = "llm.quota.limits." + key((family == null ? "" : family) + ":" + (model == null ? "" : model));
        int tpm = firstPositive(intValue(own + ".tpm"), intValue(shared + ".tpm"));
        int rpm = firstPositive(intValue(own + ".rpm"), intValue(shared + ".rpm"));
        return new QuotaLedger.Limit(tpm, rpm);
    }

    public QuotaLedger.Limit quotaLimit(ProviderProfile profile) {
        return quotaLimit(profile.quotaGroup(), profile.family(), profile.model());
    }

    /** A configured value for one profile field, provider id first, then the model key. */
    public Integer profileValue(String providerId, String model, String field) {
        Integer byProvider = intValue("llm.profiles." + providerId + "." + field);
        if (byProvider != null) {
            return byProvider;
        }
        return model == null ? null : intValue("llm.profiles." + key(model) + "." + field);
    }

    /** A configured ceiling on completion tokens for one role, or null. */
    public Integer completionBudgetCeiling(LlmRole role) {
        return role == null ? null : intValue("llm.completion-budgets." + role.name().toLowerCase(Locale.ROOT));
    }

    public static String key(String value) {
        if (value == null) {
            return "";
        }
        String folded = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        return folded.replaceAll("^-+|-+$", "");
    }

    private Integer intValue(String key) {
        String raw = lookup.get(key);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static int firstPositive(Integer first, Integer second) {
        if (first != null && first > 0) {
            return first;
        }
        return second != null && second > 0 ? second : 0;
    }
}
