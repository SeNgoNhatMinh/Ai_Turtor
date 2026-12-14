package com.ragapi.harness.turn;

/**
 * The four separate facts about a teaching strategy on one answer. Only the first three decide
 * whether the student is told "the tutor taught you this way": a strategy that was chosen but
 * cut from the prompt, or whose answer was never delivered, is not shown and not credited.
 *
 * @param strategyCode                    the chosen strategy, or null when none was chosen
 * @param strategySelected                a strategy was chosen for this turn
 * @param directiveIncludedInActualPrompt the strategy directive was in the prompt the answering
 *                                        provider received; null when that is unknown (previous path)
 * @param answerDelivered                 the student received a usable answer
 * @param adherenceObserved               the answer shows the strategy's structure; null when no
 *                                        detector exists for the strategy or nothing was delivered
 */
public record StrategyTrace(
        String strategyCode,
        boolean strategySelected,
        Boolean directiveIncludedInActualPrompt,
        boolean answerDelivered,
        Boolean adherenceObserved
) {
    public static final StrategyTrace NONE = new StrategyTrace(null, false, null, false, null);

    /**
     * @param strategyCode the plan's strategy code (null when the plan carries none)
     * @param included     {@code CompiledPrompt.includes("plan:strategy")} of the answering call,
     *                     or null when the prompt is unknown
     * @param delivered    a usable answer reached the student
     * @param answer       the delivered markdown, read by the adherence detector
     */
    public static StrategyTrace of(String strategyCode, Boolean included, boolean delivered, String answer) {
        boolean selected = strategyCode != null && !strategyCode.isBlank();
        if (!selected) {
            return new StrategyTrace(null, false, null, delivered, null);
        }
        Boolean adherence = delivered ? StrategyAdherenceDetector.observe(strategyCode, answer) : null;
        return new StrategyTrace(strategyCode.trim(), true, included, delivered, adherence);
    }

    /** The student-facing tag ("the tutor taught you this way") and the strategy's credit require all three. */
    public boolean showToStudent() {
        return strategySelected && Boolean.TRUE.equals(directiveIncludedInActualPrompt) && answerDelivered;
    }
}
