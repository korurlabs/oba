package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;

/**
 * Purpose:
 * Derives the level of a risk from its score.
 *
 * Bigger picture:
 * The score itself, likelihood x impact, is a generated column of the database; the
 * level is never stored, so it always agrees with the score. The risk mapper calls it
 * for the register and for every risk shown on an asset.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
public class ComplianceRiskLevelCalculator {

    /**
     * Purpose:
     * Maps a score to the level whose range holds it.
     *
     * Bigger picture:
     * The ranges live on {@link ComplianceRiskLevel}, so this is the one place that
     * reads them and every screen shows the same level for the same score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param score likelihood x impact, from 1 to 25
     * @return the level of the score
     * @throws IllegalArgumentException if the score is outside 1 to 25
     */
    public ComplianceRiskLevel levelOf(int score) {
        // Goal: every risk shows the level its score falls in, the same on every screen.
        // The levels are walked from low to high; their ranges do not overlap, so the first match is the only one.
        for (ComplianceRiskLevel level : ComplianceRiskLevel.values()) {
            // The score lies inside this level's range, so this is the risk's level and the walk stops.
            if (score >= level.getMinScore() && score <= level.getMaxScore()) {
                return level;
            }
        }
        throw new IllegalArgumentException("Risk score out of range: " + score);
    }
}
