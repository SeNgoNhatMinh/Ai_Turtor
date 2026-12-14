package com.ragapi.service.llm;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderProfilesTest {

    private static final Map<String, String> GROQ_FREE_TIER = Map.of(
            "llm.quota.limits.groq-openai-gpt-oss-120b.tpm", "8000",
            "llm.quota.limits.groq-openai-gpt-oss-120b.rpm", "30");

    private static LlmRuntimeSlot slot(String providerId, String family, String model) {
        return new LlmRuntimeSlot(providerId, family, providerId, model, "https://example.test/v1", "key", 15, 0,
                "ollama".equals(family) ? LlmRuntimeSlot.LlmRuntimeSlotKind.OLLAMA
                        : LlmRuntimeSlot.LlmRuntimeSlotKind.OPENAI_COMPAT);
    }

    @Test
    void everyGroqKeyOfOneModelSharesOneQuotaGroupByDefault() {
        ProviderProfiles profiles = ProviderProfiles.build(List.of(
                slot("groq-worker1", "groq", "openai/gpt-oss-120b"),
                slot("groq-1", "groq", "openai/gpt-oss-120b"),
                slot("groq-2", "groq", "openai/gpt-oss-20b")), LlmLimitSettings.of(GROQ_FREE_TIER));

        ProviderProfile worker1 = profiles.of("groq-worker1", "openai/gpt-oss-120b");
        ProviderProfile shared = profiles.of("groq-1", "openai/gpt-oss-120b");

        assertThat(worker1.quotaGroup()).isEqualTo("groq:openai/gpt-oss-120b").isEqualTo(shared.quotaGroup());
        assertThat(profiles.of("groq-2", "openai/gpt-oss-20b").quotaGroup()).isEqualTo("groq:openai/gpt-oss-20b");
        assertThat(worker1.tpm()).isEqualTo(8000);
        assertThat(worker1.rpm()).isEqualTo(30);
    }

    @Test
    void aGroupConfiguredApartKeepsTheModelsLimits() {
        Map<String, String> config = new java.util.HashMap<>(GROQ_FREE_TIER);
        config.put("llm.quota.groups.groq-worker1", "groq-worker1-org:openai/gpt-oss-120b");
        ProviderProfiles profiles = ProviderProfiles.build(List.of(
                slot("groq-worker1", "groq", "openai/gpt-oss-120b"),
                slot("groq-1", "groq", "openai/gpt-oss-120b")), LlmLimitSettings.of(config));

        ProviderProfile worker1 = profiles.of("groq-worker1", "openai/gpt-oss-120b");

        assertThat(worker1.quotaGroup()).isEqualTo("groq-worker1-org:openai/gpt-oss-120b");
        assertThat(profiles.of("groq-1", "openai/gpt-oss-120b").quotaGroup()).isEqualTo("groq:openai/gpt-oss-120b");
        assertThat(worker1.tpm()).isEqualTo(8000);
    }

    @Test
    void gptOssOnGroqIsBoundByTheApplicationCeilingWithAnExactCount() {
        ProviderProfile profile = ProviderProfiles.derive("groq-1", "groq", "openai/gpt-oss-120b",
                LlmLimitSettings.of(GROQ_FREE_TIER));

        assertThat(profile.counter().exact()).isTrue();
        assertThat(profile.contextWindowTokens()).isEqualTo(131_072);
        assertThat(profile.inputBudgetTokens(2048)).isEqualTo(5000);
        // A single request must fit the minute: 8000 - 4096 - margin.
        assertThat(profile.inputBudgetTokens(4096)).isEqualTo(8000 - 4096 - ProviderProfile.LIMIT_MARGIN_TOKENS);
    }

    @Test
    void ollamaIsBoundByItsContextWindowAndOutputLimit() {
        ProviderProfile profile = ProviderProfiles.derive("ollama", "ollama", "gemma3:4b", LlmLimitSettings.defaults());

        int completion = profile.completionTokens(2048, null, 2048);
        int budget = profile.inputBudgetTokens(completion);

        assertThat(completion).isEqualTo(768);
        int windowRoom = 4096 - 768 - ProviderProfile.LIMIT_MARGIN_TOKENS;
        assertThat(budget).isEqualTo(windowRoom - Math.max(ProviderProfile.LIMIT_MARGIN_TOKENS, windowRoom * 3 / 100));
        assertThat(profile.counter().exact()).isFalse();
    }

    @Test
    void configurationMayLowerTheInputCeilingButNeverRaiseIt() {
        LlmLimitSettings raise = LlmLimitSettings.of(Map.of("llm.profiles.nvidia-1.app-input-limit-tokens", "9000"));
        LlmLimitSettings lower = LlmLimitSettings.of(Map.of(
                "llm.profiles.nvidia-nemotron-3-5-super-vl-120b-a12b.app-input-limit-tokens", "3000"));

        assertThat(ProviderProfiles.derive("nvidia-1", "nvidia", "nvidia/nemotron-3.5-super-vl-120b-a12b", raise)
                .appInputLimitTokens()).isEqualTo(5000);
        assertThat(ProviderProfiles.derive("nvidia-1", "nvidia", "nvidia/nemotron-3.5-super-vl-120b-a12b", lower)
                .appInputLimitTokens()).isEqualTo(3000);
    }

    @Test
    void completionTokensAreRoundedUpToABuiltSizeWithinEveryCeiling() {
        ProviderProfile profile = ProviderProfiles.derive("groq-1", "groq", "openai/gpt-oss-120b", LlmLimitSettings.defaults());

        assertThat(profile.completionTokens(896, null, 2048)).isEqualTo(1024);
        assertThat(profile.completionTokens(5000, null, 2048)).isEqualTo(2048);
        assertThat(profile.completionTokens(896, 700, 2048)).isEqualTo(700);
        assertThat(profile.completionTokens(0, null, 2048)).isEqualTo(2048);
    }

    @Test
    void anUnknownModelKeepsUnknownLimits() {
        ProviderProfile profile = ProviderProfiles.derive("openrouter-primary", "openrouter", "some/new-model",
                LlmLimitSettings.defaults());

        assertThat(profile.tpm()).isZero();
        assertThat(profile.contextWindowTokens()).isZero();
        assertThat(profile.quotaGroup()).isEqualTo("openrouter:some/new-model");
        assertThat(profile.inputBudgetTokens(2048)).isEqualTo(5000 - 150);
    }
}
