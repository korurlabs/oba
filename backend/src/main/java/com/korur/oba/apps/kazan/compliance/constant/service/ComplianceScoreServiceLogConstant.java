package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for compliance score service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceScoreServiceLogConstant {

    private ComplianceScoreServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMPLIANCE_SCORE_LOCKED = "Compliance score row locked: organizationId={}, inserted={}";
    public static final String COMPLIANCE_SCORE_RECALCULATED = "Compliance score recalculated: organizationId={}, event={}, "
            + "scorePercentage={}, scoreLevel={}, snapshotWritten={}";
    public static final String COMPLIANCE_SCORE_TREND_SKIPPED_NOT_SCORED = "Compliance score trend skipped, organization not "
            + "scored yet: organizationId={}";
    public static final String COMPLIANCE_SCORE_TREND_BUILT = "Compliance score trend built: organizationId={}, windowStart={}, "
            + "days={}, points={}";
}
