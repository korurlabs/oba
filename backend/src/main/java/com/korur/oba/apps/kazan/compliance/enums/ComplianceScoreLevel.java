package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the risk band of an organization's compliance score, so a person sees at a
 * glance how exposed the organization is without reading the percentage.
 *
 * Bigger picture:
 * Each band covers a contiguous percentage range, except {@link #UNKNOWN}, which
 * marks an organization without scorable controls. Stored with the score and with
 * every history snapshot.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
public enum ComplianceScoreLevel {

    // No scorable controls yet, so there is nothing to judge.
    UNKNOWN,

    // A score of 0 to 20 percent: most of the weight is missing.
    CRITICAL,

    // A score of 21 to 40 percent.
    HIGH,

    // A score of 41 to 60 percent.
    MEDIUM,

    // A score of 61 to 80 percent.
    LOW,

    // A score of 81 to 100 percent: little weight is missing.
    MINIMAL;

    /**
     * Purpose:
     * Maps a score percentage to its band.
     *
     * Bigger picture:
     * Never returns {@link #UNKNOWN}: the caller decides that from whether any
     * control was scorable, which a percentage alone cannot tell.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param scorePercentage the score percentage, from 0 to 100
     * @return the band of the percentage
     */
    public static ComplianceScoreLevel fromPercentage(int scorePercentage) {
        if (scorePercentage <= 20) {
            return CRITICAL;
        }
        if (scorePercentage <= 40) {
            return HIGH;
        }
        if (scorePercentage <= 60) {
            return MEDIUM;
        }
        if (scorePercentage <= 80) {
            return LOW;
        }
        return MINIMAL;
    }
}
