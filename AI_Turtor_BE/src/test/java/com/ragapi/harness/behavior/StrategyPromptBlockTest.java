package com.ragapi.harness.behavior;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StrategyPromptBlockTest {

    private static final String BLOCK = StrategyPromptBlock.of(new StrategyExperimentService.StrategyChoice(
            "VISUAL_EXAMPLES", "Ví dụ trực quan", true, "reason", "Use one concrete picture."));

    @Test
    void theStrategyIsSplitFromTheOtherDirectives() {
        StrategyPromptBlock.Split split = StrategyPromptBlock.split("- Before.\n" + BLOCK + "\n- After.");

        assertThat(split.strategy()).isEqualTo(BLOCK);
        assertThat(split.rest()).isEqualTo("- Before.\n\n- After.");
    }

    @Test
    void contextWithoutAStrategyIsLeftAsItIs() {
        StrategyPromptBlock.Split split = StrategyPromptBlock.split("- Teacher note.");

        assertThat(split.strategy()).isNull();
        assertThat(split.rest()).isEqualTo("- Teacher note.");
        assertThat(StrategyPromptBlock.split(null).strategy()).isNull();
    }
}
