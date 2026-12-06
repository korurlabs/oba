package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for risk and asset controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRiskControllerResponseConstant {

    private ComplianceRiskControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_RISK_LIST_RETRIEVED = "Risks retrieved successfully";
    public static final String RESPONSE_RISK_CREATED = "Risk created successfully";
    public static final String RESPONSE_RISK_UPDATED = "Risk updated successfully";
    public static final String RESPONSE_RISK_DELETED = "Risk deleted successfully";
    public static final String RESPONSE_RISK_ASSETS_UPDATED = "Risk assets updated successfully";
    public static final String RESPONSE_RISK_REQUIREMENTS_UPDATED = "Risk requirements updated successfully";
    public static final String RESPONSE_RISK_VULNERABILITIES_UPDATED = "Risk vulnerabilities updated successfully";
}
