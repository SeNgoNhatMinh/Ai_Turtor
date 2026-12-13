package com.ragapi.harness.context;

import java.util.List;

/**
 * One rendering of a {@link ContextPack} for one budget: the text sent and what was left out.
 *
 * @param tokens          input tokens of {@code text}, counted by {@code countMethod}
 * @param droppedUnitIds  optional units left out to fit; empty when everything fitted
 * @param evidenceIds     evidence ids (E1…) whose passages are in the text
 * @param evidenceHash    short hash of the included evidence, to tie a verdict to what was read
 */
public record CompiledPrompt(
        String purpose,
        String text,
        int tokens,
        String countMethod,
        int budgetTokens,
        List<String> includedUnitIds,
        List<String> droppedUnitIds,
        List<String> evidenceIds,
        String evidenceHash
) {
    public CompiledPrompt {
        includedUnitIds = includedUnitIds == null ? List.of() : List.copyOf(includedUnitIds);
        droppedUnitIds = droppedUnitIds == null ? List.of() : List.copyOf(droppedUnitIds);
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }

    public boolean includes(String unitId) {
        return includedUnitIds.contains(unitId);
    }
}
