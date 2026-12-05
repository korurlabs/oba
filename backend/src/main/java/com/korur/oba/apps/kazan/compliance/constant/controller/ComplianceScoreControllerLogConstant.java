package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for compliance score controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceScoreControllerLogConstant {

    private ComplianceScoreControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMPLIANCE_SCORE_GET_REQUEST = "Received request to get the compliance score";
    public static final String COMPLIANCE_SCORE_GET_COMPLETED = "Get compliance score request completed";

    public static final String COMPLIANCE_SCORE_TREND_REQUEST = "Received request to get the compliance score trend";
    public static final String COMPLIANCE_SCORE_TREND_COMPLETED = "Get compliance score trend request completed";
}
