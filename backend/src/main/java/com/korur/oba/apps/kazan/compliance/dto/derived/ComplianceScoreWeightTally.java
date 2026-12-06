package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Holds the achieved and the achievable weight of a set of scorable controls,
 * summed by {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService}.
 *
 * Bigger picture:
 * Immutable: adding a control returns a new tally, so one tally per category and
 * one overall can be kept in a map without sharing state. The score percentage is
 * the achieved weight as a share of the achievable weight.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param achievedWeight the sum of weight times outcome factor
 * @param possibleWeight the sum of the weights
 */
public record ComplianceScoreWeightTally(

        // Sum of each control's weight times the factor of its outcome.
        double achievedWeight,

        // Sum of the weights, what the controls would give if all passed.
        int possibleWeight
) {

    // The tally of no control, the start value of every sum.
    public static final ComplianceScoreWeightTally EMPTY = new ComplianceScoreWeightTally(0.0, 0);

    /**
     * Purpose:
     * Returns this tally with one more control added.
     *
     * Bigger picture:
     * Leaves this tally as it is, so a caller can keep it as a map value and
     * replace it with the result.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param weight        the control's weight
     * @param outcomeFactor the factor of the control's outcome, from 0.0 to 1.0
     * @return the new tally
     */
    public ComplianceScoreWeightTally add(int weight, double outcomeFactor) {
        return new ComplianceScoreWeightTally(achievedWeight + weight * outcomeFactor, possibleWeight + weight);
    }

    /**
     * Purpose:
     * Tells whether at least one control with a weight was added.
     *
     * Bigger picture:
     * A tally without weight has no meaningful percentage, so an organization whose
     * overall tally has none is not scorable and gets the level UNKNOWN.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @return true when the possible weight is above 0
     */
    public boolean hasWeight() {
        return possibleWeight > 0;
    }

    /**
     * Purpose:
     * Gives the achieved weight as a rounded percentage of the possible weight.
     *
     * Bigger picture:
     * The number shown as the score and as each category's share. An empty tally
     * gives 0 instead of dividing by zero.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @return the percentage, from 0 to 100
     */
    public int toPercentage() {
        if (possibleWeight == 0) {
            return 0;
        }
        return (int) Math.round(achievedWeight / possibleWeight * 100.0);
    }
}
