package com.ragapi.dto;

import java.util.List;

/**
 * What a planned turn (the turn pipeline) did, for telemetry and the strategy record; never sent to
 * clients. It holds counts, ids and hashes only: no prompt text and no student data.
 *
 * @param action            the turn's action
 * @param writerProvider    provider that wrote the delivered answer, when the gateway reports it
 * @param promptTokens      input tokens of the writer prompt that produced the delivered answer
 * @param tokenCountMethod  how those tokens were counted (exact tokenizer or a labelled estimate)
 * @param droppedUnitIds    optional context units left out to fit that prompt
 * @param evidenceIds       evidence passages (E1…) the writer prompt carried
 * @param evidenceHash      short hash of those passages
 * @param strategyIncluded  the approved strategy was in the prompt actually sent
 * @param verification      DELIVERED, DELIVERED_WITH_REMOVALS, NOT_COVERED, CHECK_FAILED, REFUSED,
 *                          OVERFLOW, DEADLINE, UNAVAILABLE or ERROR
 * @param removedUnits      answer units the check removed
 * @param probeDelivered    the one probe question passed the check and is in the answer
 * @param probeDropped      a probe was written and is not delivered
 * @param writerCalls       Worker 1 calls made (the first plus at most one repair)
 * @param repairs           repairs made (at most one)
 * @param rejectedRule      the action rule the last rejected answer broke, or null
 */
public record TurnPipelineTrace(
        String turnId,
        String action,
        String plannedBy,
        String writerProvider,
        String writerModel,
        String quotaGroup,
        int promptTokens,
        String tokenCountMethod,
        int promptBudgetTokens,
        List<String> droppedUnitIds,
        List<String> evidenceIds,
        String evidenceHash,
        boolean strategyIncluded,
        String verification,
        int removedUnits,
        boolean probeDelivered,
        boolean probeDropped,
        int writerCalls,
        int repairs,
        String rejectedRule,
        long elapsedMs
) {
    public TurnPipelineTrace {
        droppedUnitIds = droppedUnitIds == null ? List.of() : List.copyOf(droppedUnitIds);
        evidenceIds = evidenceIds == null ? List.of() : List.copyOf(evidenceIds);
    }
}
