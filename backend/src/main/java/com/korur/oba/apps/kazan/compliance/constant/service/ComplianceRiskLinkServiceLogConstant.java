package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for the risk link service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRiskLinkServiceLogConstant {

    private ComplianceRiskLinkServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RISK_ASSETS_SET = "Risk assets set: riskId={}, organizationId={}, assets={}";

    public static final String RISK_REQUIREMENTS_SET = "Risk requirements set: riskId={}, organizationId={}, "
            + "frameworkKey={}, requirements={}";

    public static final String RISK_VULNERABILITIES_SET = "Risk vulnerabilities set: riskId={}, organizationId={}, "
            + "vulnerabilities={}";
}
