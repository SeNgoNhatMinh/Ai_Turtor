package com.ragapi.harness.context;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContextCompilerTest {

    /** One token per character keeps the arithmetic of these tests readable. */
    private static final TokenCounter CHARS = TokenCounter.charRatio(1.0);

    private static ContextPack lesson(String... evidence) {
        ContextPack.Builder builder = ContextPack.builder("writer:EXPLAIN")
                .section(ContextSectionKind.CORE_POLICY, "LANGUAGE",
                        ContextUnit.required("policy:language", "Reply in Vietnamese."))
                .section(ContextSectionKind.LEARNER_SLICE, "STUDENT LEARNING CONTEXT",
                        ContextUnit.required("learner:misconception", "Confuses WHERE with HAVING."),
                        ContextUnit.optional("learner:strength", "Strong on SELECT.", 10))
                .section(ContextSectionKind.TURN_PLAN, "TURN PLAN",
                        ContextUnit.required("plan:action", "Action: EXPLAIN"))
                .section(ContextSectionKind.USER_TURN, "STUDENT QUESTION",
                        ContextUnit.required("user:question", "What does HAVING do?"));
        ContextUnit[] passages = new ContextUnit[evidence.length];
        for (int i = 0; i < evidence.length; i++) {
            passages[i] = ContextUnit.evidence("E" + (i + 1), evidence[i], i == 0, 100 - i);
        }
        return builder.section(ContextSectionKind.EVIDENCE_PACK, "COURSE MATERIAL CONTEXT", passages).build();
    }

    @Test
    void everythingFitsAndIsRenderedInSectionOrder() {
        CompiledPrompt prompt = ContextCompiler.compile(lesson("HAVING filters groups."),
                new PromptBudget(10_000, CHARS));

        assertThat(prompt.droppedUnitIds()).isEmpty();
        assertThat(prompt.evidenceIds()).containsExactly("E1");
        String text = prompt.text();
        assertThat(text.indexOf("COURSE MATERIAL CONTEXT:")).isLessThan(text.indexOf("TURN PLAN:"));
        assertThat(text.indexOf("TURN PLAN:")).isLessThan(text.indexOf("STUDENT QUESTION:"));
        assertThat(prompt.tokens()).isEqualTo(text.length());
    }

    @Test
    void optionalUnitsAreDroppedWholeLowestPriorityFirst() {
        ContextPack pack = lesson("HAVING filters groups after GROUP BY.",
                "WHERE filters rows before grouping.", "An unrelated passage about indexes.");
        int full = ContextCompiler.compile(pack, new PromptBudget(10_000, CHARS)).tokens();

        CompiledPrompt prompt = ContextCompiler.compile(pack, new PromptBudget(full - 10, CHARS));

        assertThat(prompt.droppedUnitIds()).containsExactly("learner:strength");
        assertThat(prompt.text()).doesNotContain("Strong on");
        assertThat(prompt.tokens()).isLessThanOrEqualTo(full - 10);

        // Each unit leaves with its own line break.
        int withoutStrengthAndThirdPassage = full - ("Strong on SELECT.".length() + 1)
                - ("An unrelated passage about indexes.".length() + 1);
        CompiledPrompt tighter = ContextCompiler.compile(pack,
                new PromptBudget(withoutStrengthAndThirdPassage, CHARS));
        assertThat(tighter.droppedUnitIds()).containsExactly("learner:strength", "evidence:E3");
        assertThat(tighter.text()).contains("WHERE filters rows before grouping.");
        assertThat(tighter.text()).doesNotContain("indexes");
        assertThat(tighter.evidenceIds()).containsExactly("E1", "E2");
    }

    @Test
    void aKeptUnitIsNeverCutPartWay() {
        ContextPack pack = lesson("HAVING filters groups after GROUP BY.",
                "WHERE filters rows before grouping, and it cannot use aggregates.");
        int full = ContextCompiler.compile(pack, new PromptBudget(10_000, CHARS)).tokens();

        for (int budget = full; budget > full - 120; budget--) {
            CompiledPrompt prompt;
            try {
                prompt = ContextCompiler.compile(pack, new PromptBudget(budget, CHARS));
            } catch (ContextOverflowException overflow) {
                break;
            }
            for (ContextUnit unit : pack.units()) {
                boolean kept = prompt.includes(unit.id());
                assertThat(prompt.text().contains(unit.text())).as(unit.id() + " at " + budget).isEqualTo(kept);
            }
        }
    }

    @Test
    void protectedPartsThatDoNotFitFailExplicitly() {
        ContextPack pack = lesson("HAVING filters groups after GROUP BY.");

        assertThatThrownBy(() -> ContextCompiler.compile(pack, new PromptBudget(40, CHARS)))
                .isInstanceOf(ContextOverflowException.class)
                .satisfies(error -> {
                    ContextOverflowException overflow = (ContextOverflowException) error;
                    assertThat(overflow.budgetTokens()).isEqualTo(40);
                    assertThat(overflow.protectedTokens()).isGreaterThan(40);
                    assertThat(overflow.protectedUnitIds())
                            .contains("policy:language", "learner:misconception", "plan:action",
                                    "user:question", "evidence:E1");
                });
    }

    @Test
    void aSectionWhoseUnitsWereAllDroppedIsNotRendered() {
        ContextPack pack = ContextPack.builder("writer:HINT")
                .section(ContextSectionKind.CONVERSATION_SLICE, "RECENT CONVERSATION",
                        ContextUnit.optional("history:1", "Student asked about joins.", 1))
                .section(ContextSectionKind.USER_TURN, "STUDENT QUESTION",
                        ContextUnit.required("user:question", "Give me a hint."))
                .build();

        CompiledPrompt prompt = ContextCompiler.compile(pack, new PromptBudget(40, CHARS));

        assertThat(prompt.text()).isEqualTo("STUDENT QUESTION:\nGive me a hint.");
        assertThat(prompt.droppedUnitIds()).containsExactly("history:1");
    }

    @Test
    void renderingAgainForALargerBudgetRestoresWhatASmallerOneDropped() {
        ContextPack pack = lesson("HAVING filters groups after GROUP BY.", "WHERE filters rows.");
        int full = ContextCompiler.compile(pack, new PromptBudget(10_000, CHARS)).tokens();

        CompiledPrompt small = ContextCompiler.compile(pack, new PromptBudget(full - 25, CHARS));
        CompiledPrompt large = ContextCompiler.compile(pack, new PromptBudget(full, CHARS));

        assertThat(small.droppedUnitIds()).isNotEmpty();
        assertThat(large.droppedUnitIds()).isEmpty();
        assertThat(large.evidenceHash()).isNotEqualTo(small.evidenceHash());
    }

    @Test
    void duplicateUnitIdsAreRejected() {
        ContextPack pack = ContextPack.builder("writer:EXPLAIN")
                .section(ContextSectionKind.CORE_POLICY, "RULES",
                        ContextUnit.required("rule", "One."), ContextUnit.required("rule", "Two."))
                .build();

        assertThatThrownBy(() -> ContextCompiler.compile(pack, PromptBudget.legacyDefault()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anExactSourceIsSentWholeOrRefused() {
        PromptSource verifier = PromptSource.exact("verify.lesson", "x".repeat(50));

        assertThat(verifier.render(new PromptBudget(50, CHARS)).text()).hasSize(50);
        assertThatThrownBy(() -> verifier.render(new PromptBudget(49, CHARS)))
                .isInstanceOf(ContextOverflowException.class);
    }

    @Test
    void aLegacySourceIsFittedFromTheOriginalEachTime() {
        String original = "STUDENT QUESTION:\nWhat is HAVING?\n\nCOURSE MATERIAL CONTEXT:\n" + "HAVING filters. ".repeat(400);
        PromptSource legacy = PromptSource.legacy("writer.legacy", original);

        CompiledPrompt small = legacy.render(new PromptBudget(1_500, TokenCounter.charRatio(3.0)));
        CompiledPrompt large = legacy.render(new PromptBudget(10_000, TokenCounter.charRatio(3.0)));

        assertThat(small.tokens()).isLessThanOrEqualTo(1_500);
        assertThat(small.droppedUnitIds()).containsExactly("legacy-fit");
        assertThat(large.text()).isEqualTo(original);
        assertThat(List.of(large.droppedUnitIds())).containsExactly(List.of());
    }
}
