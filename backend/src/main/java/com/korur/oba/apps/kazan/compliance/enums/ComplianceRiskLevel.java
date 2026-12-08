package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names the level of a risk score (likelihood times impact, 1 to 25). The level is
 * derived and never stored, so it can never disagree with the score. Also the scale of
 * a risk's residual level, which is recorded as a level only.
 *
 * Bigger picture:
 * Each level is a closed range of scores, and the ranges leave no gap, so every score
 * has exactly one level. The risk register and the risk level calculator read the
 * ranges from here, so the bands of the risk method live in one place.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public enum ComplianceRiskLevel {

    // 1 to 5: acceptable with the existing policies.
    LOW(1, 5),

    // 6 to 10: treatment within a normal period.
    MEDIUM(6, 10),

    // 11 to 15: priority treatment.
    HIGH(11, 15),

    // 16 to 25: immediate action, top management informed.
    CRITICAL(16, 25);

    // Lowest score of the level, inclusive.
    private final int minScore;

    // Highest score of the level, inclusive.
    private final int maxScore;

    /**
     * Purpose:
     * Binds a level to its closed range of scores.
     *
     * Bigger picture:
     * Only the constants above call it, so the bands are fixed at compile time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param minScore the lowest score of the level, inclusive
     * @param maxScore the highest score of the level, inclusive
     */
    ComplianceRiskLevel(int minScore, int maxScore) {
        this.minScore = minScore;
        this.maxScore = maxScore;
    }

    /**
     * Purpose:
     * Returns the lowest score of the level.
     *
     * Bigger picture:
     * Read by the risk level calculator to place a score in its band.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the lowest score, inclusive
     */
    public int getMinScore() {
        return minScore;
    }

    /**
     * Purpose:
     * Returns the highest score of the level.
     *
     * Bigger picture:
     * Read by the risk level calculator to place a score in its band.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the highest score, inclusive
     */
    public int getMaxScore() {
        return maxScore;
    }
}
