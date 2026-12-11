package com.ragapi.harness.util;

/**
 * A material-grounded prompt whose mandatory part (grounding rules, question and what follows it)
 * plus the minimum course material does not fit the provider budget. The caller answers with an
 * unavailable message instead of sending a prompt without its grounding rules.
 */
public class PromptBudgetExceededException extends IllegalStateException {

    public PromptBudgetExceededException(int originalChars, int smallestChars, int maxChars) {
        super("Grounded prompt does not fit the input budget: " + originalChars + " chars, at least "
                + smallestChars + " after fitting, budget " + maxChars);
    }
}
