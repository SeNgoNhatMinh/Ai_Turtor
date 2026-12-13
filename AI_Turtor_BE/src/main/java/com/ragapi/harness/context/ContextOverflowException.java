package com.ragapi.harness.context;

import java.util.List;

/**
 * The protected parts of a context alone exceed the budget. Nothing is dropped silently: the
 * caller must choose a provider with a larger window, a smaller evidence set, or refuse.
 */
public class ContextOverflowException extends RuntimeException {

    private final String purpose;
    private final int protectedTokens;
    private final int budgetTokens;
    private final List<String> protectedUnitIds;

    public ContextOverflowException(String purpose, int protectedTokens, int budgetTokens, List<String> protectedUnitIds) {
        super("Protected context for " + purpose + " needs " + protectedTokens
                + " tokens; the budget is " + budgetTokens);
        this.purpose = purpose;
        this.protectedTokens = protectedTokens;
        this.budgetTokens = budgetTokens;
        this.protectedUnitIds = protectedUnitIds == null ? List.of() : List.copyOf(protectedUnitIds);
    }

    public String purpose() {
        return purpose;
    }

    public int protectedTokens() {
        return protectedTokens;
    }

    public int budgetTokens() {
        return budgetTokens;
    }

    public List<String> protectedUnitIds() {
        return protectedUnitIds;
    }
}
