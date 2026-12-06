package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;

/**
 * Purpose:
 * Holds the result of scoring a set of controls with
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService}.
 *
 * Bigger picture:
 * An internal value, never sent to a client as is: the score service stores the
 * percentage and level on the score row and maps the breakdown into the score
 * response.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param scorable            whether at least one control had an outcome that counts
 * @param scorePercentage     weighted score from 0 to 100; 0 when not scorable
 * @param scoreLevel          band of the percentage; UNKNOWN when not scorable
 * @param breakdownByCategory percentage per category name, only for categories with a scorable control
 */
public record ComplianceScoreCalculation(

        // True when at least one control had an outcome that counts.
        boolean scorable,

        // Weighted score from 0 to 100; 0 when nothing is scorable.
        int scorePercentage,

        // Risk band of the percentage; UNKNOWN when nothing is scorable.
        ComplianceScoreLevel scoreLevel,

        // Percentage per category name, only for categories with a scorable control.
        Map<String, Integer> breakdownByCategory
) {
}
