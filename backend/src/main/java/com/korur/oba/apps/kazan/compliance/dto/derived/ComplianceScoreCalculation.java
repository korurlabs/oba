package com.korur.oba.apps.kazan.compliance.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;

/**
 * Result of scoring a set of controls with
 * {@link com.korur.oba.apps.kazan.compliance.service.ComplianceScoreCalculateService}.
 *
 * @param scorable            whether at least one control had an outcome that counts
 * @param scorePercentage     weighted score from 0 to 100; 0 when not scorable
 * @param scoreLevel          band of the percentage; UNKNOWN when not scorable
 * @param breakdownByCategory percentage per category name, only for categories with a scorable control
 */
public record ComplianceScoreCalculation(
        boolean scorable,
        int scorePercentage,
        ComplianceScoreLevel scoreLevel,
        Map<String, Integer> breakdownByCategory
) {
}
