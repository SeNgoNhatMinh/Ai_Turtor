package com.ragapi.service.llm;

import com.ragapi.harness.context.ModelTokenCounters;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Provider profiles of the active slots. Model facts known here are only the ones that can
 * lower a budget (a context window, a completion ceiling); per-minute quotas come from
 * configuration, so nothing in this class can raise what a provider is sent.
 */
public final class ProviderProfiles {

    /**
     * gpt-oss-120b and gpt-oss-20b: 131,072-token context, up to 65,536 completion tokens (model
     * cards and Groq's model page; not re-checked by this change). Used only as upper bounds.
     */
    private static final int GPT_OSS_CONTEXT_TOKENS = 131_072;
    private static final int GPT_OSS_GROQ_COMPLETION_TOKENS = 65_536;

    private final Map<String, ProviderProfile> byProvider;
    private final LlmLimitSettings settings;

    private ProviderProfiles(Map<String, ProviderProfile> byProvider, LlmLimitSettings settings) {
        this.byProvider = byProvider;
        this.settings = settings;
    }

    public static ProviderProfiles build(List<LlmRuntimeSlot> slots, LlmLimitSettings settings) {
        LlmLimitSettings effective = settings == null ? LlmLimitSettings.defaults() : settings;
        Map<String, ProviderProfile> profiles = new LinkedHashMap<>();
        for (LlmRuntimeSlot slot : slots == null ? List.<LlmRuntimeSlot>of() : slots) {
            String family = slot.kind() == LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA ? "ollama" : slot.family();
            profiles.put(slot.providerId(), derive(slot.providerId(), family, slot.model(), effective));
        }
        return new ProviderProfiles(Map.copyOf(profiles), effective);
    }

    /** The profile of a provider; one that was not registered is derived from its id and model. */
    public ProviderProfile of(String providerId, String model) {
        ProviderProfile known = byProvider.get(providerId);
        if (known != null && (model == null || model.equalsIgnoreCase(known.model()))) {
            return known;
        }
        return derive(providerId, familyOf(providerId), model, settings);
    }

    public static ProviderProfile derive(String providerId, String family, String model, LlmLimitSettings settings) {
        LlmLimitSettings effective = settings == null ? LlmLimitSettings.defaults() : settings;
        String fam = family == null || family.isBlank() ? familyOf(providerId) : family.trim().toLowerCase(Locale.ROOT);
        int contextWindow = 0;
        int completionLimit = 0;
        String base = model == null ? "" : model.trim().toLowerCase(Locale.ROOT);
        if (base.contains("gpt-oss")) {
            contextWindow = GPT_OSS_CONTEXT_TOKENS;
            if ("groq".equals(fam)) {
                completionLimit = GPT_OSS_GROQ_COMPLETION_TOKENS;
            }
        }
        if ("ollama".equals(fam)) {
            // Ollama cuts a prompt longer than num_ctx without an error: its window is a hard limit here.
            contextWindow = effective.ollamaNumCtx();
            completionLimit = effective.ollamaNumPredict();
        }
        Integer appInput = effective.profileValue(providerId, model, "app-input-limit-tokens");
        Integer window = effective.profileValue(providerId, model, "context-window-tokens");
        Integer completion = effective.profileValue(providerId, model, "completion-limit-tokens");
        // Configuration may lower the application ceiling for one provider, never raise it.
        int appInputLimit = appInput != null && appInput > 0
                ? Math.min(appInput, effective.maxInputTokens())
                : effective.maxInputTokens();
        if (window != null && window > 0) {
            contextWindow = window;
        }
        if (completion != null && completion > 0) {
            completionLimit = completion;
        }
        String group = effective.quotaGroupOverride(providerId);
        if (group == null) {
            group = defaultQuotaGroup(fam, model);
        }
        QuotaLedger.Limit limit = effective.quotaLimit(group, fam, model);
        return new ProviderProfile(providerId, fam, model, appInputLimit, contextWindow, completionLimit,
                limit.tpm(), limit.rpm(), group,
                ModelTokenCounters.forModel(model, effective.charsPerToken()));
    }

    /**
     * Every key of one family shares one group per model unless configuration says otherwise:
     * whether two keys belong to different organizations cannot be told from the keys.
     */
    public static String defaultQuotaGroup(String family, String model) {
        String fam = family == null || family.isBlank() ? "unknown" : family.trim().toLowerCase(Locale.ROOT);
        String mod = model == null || model.isBlank() ? "unknown" : model.trim().toLowerCase(Locale.ROOT);
        return fam + ":" + mod;
    }

    /** "groq-worker1" and "groq-2" are groq; "openrouter-primary" is openrouter. */
    static String familyOf(String providerId) {
        if (providerId == null || providerId.isBlank()) {
            return "unknown";
        }
        String id = providerId.trim().toLowerCase(Locale.ROOT);
        int dash = id.indexOf('-');
        return dash > 0 ? id.substring(0, dash) : id;
    }

    public List<ProviderProfile> all() {
        return List.copyOf(byProvider.values());
    }
}
