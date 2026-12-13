package com.ragapi.harness.gateway;

import com.ragapi.harness.turn.TutorAction;

/**
 * Default output budgets per role. gpt-oss spends part of the budget on reasoning, so these
 * stay generous until measured usage says otherwise; the provider layer may lower them by
 * configuration and always caps them by the model's completion limit.
 */
public final class CompletionBudgets {

    public static final int LEGACY_MAX_OUTPUT_TOKENS = 2048;

    private CompletionBudgets() {
    }

    public static int writer(TutorAction action) {
        if (action == null) {
            return LEGACY_MAX_OUTPUT_TOKENS;
        }
        return switch (action) {
            case ASK_DIAGNOSIS -> 768;
            case HINT -> 896;
            case CHECK_ATTEMPT -> 1280;
            case RECAP -> 1536;
            case EXPLAIN, RETEACH, TEACH_LESSON -> LEGACY_MAX_OUTPUT_TOKENS;
        };
    }

    /** A verdict per unit: grows with the units to check, within the previous ceiling. */
    public static int reviewer(int units) {
        return Math.max(768, Math.min(LEGACY_MAX_OUTPUT_TOKENS, 512 + 48 * Math.max(0, units)));
    }

    public static int planner() {
        return 512;
    }

    public static int quiz(int items) {
        return Math.max(768, Math.min(LEGACY_MAX_OUTPUT_TOKENS, 384 + 256 * Math.max(1, items)));
    }
}
