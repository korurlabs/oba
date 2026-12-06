package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;

/**
 * Derives the level of a risk from its score. The score itself, likelihood x impact,
 * is a generated column of the database; the level is never stored, so it always
 * agrees with the score.
 */
@Component
public class ComplianceRiskLevelCalculator {

    /**
     * Maps a score to the level whose range holds it.
     *
     * @param score likelihood x impact, from 1 to 25
     * @return the level of the score
     * @throws IllegalArgumentException if the score is outside 1 to 25
     */
    public ComplianceRiskLevel levelOf(int score) {
        for (ComplianceRiskLevel level : ComplianceRiskLevel.values()) {
            if (score >= level.getMinScore() && score <= level.getMaxScore()) {
                return level;
            }
        }
        throw new IllegalArgumentException("Risk score out of range: " + score);
    }
}
