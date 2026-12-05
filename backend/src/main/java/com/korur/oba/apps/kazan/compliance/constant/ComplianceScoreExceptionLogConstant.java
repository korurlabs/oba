package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Log message constants for compliance score exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceScoreExceptionLogConstant {

    private ComplianceScoreExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for a score row that is missing where the scoring lock should have created it.
     */
    public static final String COMPLIANCE_SCORE_ROW_MISSING = "Compliance score row missing for organization {}: "
            + "the scoring lock was not taken before the recalculation";
}
