package com.ragapi.harness.adaptive;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Deployment-tunable part of the adaptive review: when an early review starts,
 * when low quiz accuracy forces HIGH_SUPPORT, and whether the AI applies its
 * support-level decision on its own.
 *
 * <p>The defaults keep the production behaviour: the thresholds of
 * {@link AdaptiveReviewPolicy#DEFAULTS}, and a level change waits for the
 * teacher. A demo stack lowers the thresholds and turns auto-apply on, so a
 * couple of wrong quiz answers visibly switch the student to more support.
 */
@Component
public class AdaptiveReviewSettings {

    private final AdaptiveReviewPolicy.Thresholds thresholds;
    private final boolean autoApplySupportLevel;

    public AdaptiveReviewSettings(
            @Value("${adaptive.review.early-same-concept-wrong:2}") int earlySameConceptWrong,
            @Value("${adaptive.review.early-total-wrong:3}") int earlyTotalWrong,
            @Value("${adaptive.review.early-correct-streak:4}") int earlyCorrectStreak,
            @Value("${adaptive.review.struggling-min-graded:3}") int strugglingMinGraded,
            @Value("${adaptive.review.struggling-max-accuracy:34}") int strugglingMaxAccuracy,
            @Value("${adaptive.review.auto-apply-support-level:false}") boolean autoApplySupportLevel
    ) {
        this.thresholds = new AdaptiveReviewPolicy.Thresholds(
                earlySameConceptWrong,
                earlyTotalWrong,
                earlyCorrectStreak,
                strugglingMinGraded,
                strugglingMaxAccuracy);
        this.autoApplySupportLevel = autoApplySupportLevel;
    }

    /** Production defaults: the policy constants, and teacher approval before a level change. */
    public static AdaptiveReviewSettings defaults() {
        AdaptiveReviewPolicy.Thresholds d = AdaptiveReviewPolicy.DEFAULTS;
        return new AdaptiveReviewSettings(d.earlySameConceptWrong(), d.earlyTotalWrong(),
                d.earlyCorrectStreak(), d.strugglingMinGraded(), d.strugglingMaxAccuracy(), false);
    }

    public AdaptiveReviewPolicy.Thresholds thresholds() {
        return thresholds;
    }

    /** When true, the AI's guarded level decision takes effect at once; the teacher can still revert it. */
    public boolean autoApplySupportLevel() {
        return autoApplySupportLevel;
    }
}
