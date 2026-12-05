package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Achieved and achievable weight of a set of scorable controls, summed by
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService}.
 *
 * Immutable: adding a control returns a new tally, so one tally per category and
 * one overall can be kept in a map without sharing state.
 *
 * @param achievedWeight the sum of weight times outcome factor
 * @param possibleWeight the sum of the weights
 */
public record ComplianceScoreWeightTally(double achievedWeight, int possibleWeight) {

    /**
     * The tally of no control.
     */
    public static final ComplianceScoreWeightTally EMPTY = new ComplianceScoreWeightTally(0.0, 0);

    /**
     * Returns this tally with one more control added.
     *
     * @param weight        the control's weight
     * @param outcomeFactor the factor of the control's outcome, from 0.0 to 1.0
     * @return the new tally
     */
    public ComplianceScoreWeightTally add(int weight, double outcomeFactor) {
        return new ComplianceScoreWeightTally(achievedWeight + weight * outcomeFactor, possibleWeight + weight);
    }

    /**
     * Whether at least one control with a weight was added.
     */
    public boolean hasWeight() {
        return possibleWeight > 0;
    }

    /**
     * The achieved weight as a rounded percentage of the possible weight; 0 for
     * an empty tally.
     */
    public int toPercentage() {
        if (possibleWeight == 0) {
            return 0;
        }
        return (int) Math.round(achievedWeight / possibleWeight * 100.0);
    }
}
