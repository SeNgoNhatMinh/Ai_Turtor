package com.ragapi.harness.turn;

import java.util.Optional;

/**
 * Optional model-backed second opinion for turns the rules cannot place with confidence. The
 * planner consults it only when {@code tutor.turn-pipeline.llm-planner-enabled} is true and a
 * bean exists; none ships with the rules, so by default no planner call reaches a model.
 */
public interface TurnPlanRefiner {

    /** A replacement plan, or empty to keep the rule plan. Must not throw. */
    Optional<TurnPlan> refine(TurnPlannerInput input, TurnPlan rulePlan);
}
