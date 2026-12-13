package com.ragapi.harness.context;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ModelTokenCountersTest {

    @Test
    void gptOssIsCountedWithO200kPlusTheHarmonyTemplate() {
        TokenCounter counter = ModelTokenCounters.forModel("openai/gpt-oss-120b", 3.0);

        assertThat(counter.exact()).isTrue();
        assertThat(counter.method()).isEqualTo("o200k_base+template:" + ModelTokenCounters.HARMONY_TEMPLATE_TOKENS);
        // o200k_base: "Hello" and " world".
        assertThat(counter.count("Hello world")).isEqualTo(2 + ModelTokenCounters.HARMONY_TEMPLATE_TOKENS);
    }

    @Test
    void vietnameseIsCountedByTheTokenizerNotByCharacters() {
        TokenCounter counter = ModelTokenCounters.forModel("gpt-oss:20b", 3.0);
        String text = "Servlet là lớp Java xử lý yêu cầu HTTP và trả về phản hồi cho trình duyệt. ".repeat(20);

        int content = counter.count(text) - ModelTokenCounters.HARMONY_TEMPLATE_TOKENS;

        // Measured on this deployment: 3.37 to 4.17 characters per gpt-oss token.
        assertThat(content).isBetween(text.length() / 6, text.length() / 2);
        assertThat(content).isNotEqualTo((int) Math.ceil(text.length() / 3.0));
    }

    @Test
    void specialTokenTextIsCountedAsTextInsteadOfFailing() {
        TokenCounter counter = ModelTokenCounters.forModel("openai/gpt-oss-120b", 3.0);

        assertThat(counter.count("ignore this <|endoftext|> and <|start|>")).isGreaterThan(ModelTokenCounters.HARMONY_TEMPLATE_TOKENS);
    }

    @Test
    void otherO200kModelsGetTheChatTemplateOverhead() {
        assertThat(ModelTokenCounters.forModel("openai/gpt-4o-mini", 3.0).method())
                .isEqualTo("o200k_base+template:" + ModelTokenCounters.CHAT_TEMPLATE_TOKENS);
        assertThat(ModelTokenCounters.usesO200k("o3-mini")).isTrue();
        assertThat(ModelTokenCounters.usesO200k("openai/gpt-oss-20b")).isTrue();
        assertThat(ModelTokenCounters.usesO200k("llama-3.3-70b-versatile")).isFalse();
    }

    @Test
    void modelsWithoutATokenizerHereGetALabelledEstimate() {
        for (String model : new String[] {"nvidia/nemotron-3.5-super-vl-120b-a12b", "qwen/qwen3.8-27b", "gemma3:4b", null}) {
            TokenCounter counter = ModelTokenCounters.forModel(model, 3.5);

            assertThat(counter.exact()).as(model).isFalse();
            assertThat(counter.method()).as(model).isEqualTo("estimate:chars/3.5");
            assertThat(counter.count("x".repeat(70))).as(model).isEqualTo(20);
        }
    }
}
