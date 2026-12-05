package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for compliance score controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceScoreControllerResponseConstant {

    private ComplianceScoreControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_COMPLIANCE_SCORE_RETRIEVED = "Compliance score retrieved successfully";
    public static final String RESPONSE_COMPLIANCE_SCORE_TREND_RETRIEVED = "Compliance score trend retrieved successfully";
}
