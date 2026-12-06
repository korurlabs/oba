package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Level of a risk score (likelihood x impact, 1 to 25), derived and never stored,
 * so the level can never disagree with the score. Also the scale of a risk's
 * residual level, which is recorded as a level only.
 *
 * Each level is a closed range of scores, and the ranges leave no gap.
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

    private final int minScore;
    private final int maxScore;

    ComplianceRiskLevel(int minScore, int maxScore) {
        this.minScore = minScore;
        this.maxScore = maxScore;
    }

    public int getMinScore() {
        return minScore;
    }

    public int getMaxScore() {
        return maxScore;
    }
}
