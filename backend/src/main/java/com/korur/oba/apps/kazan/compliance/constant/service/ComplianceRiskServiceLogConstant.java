package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for the risk command service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRiskServiceLogConstant {

    private ComplianceRiskServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RISK_CREATED = "Risk created: id={}, organizationId={}, key={}, score={}, assets={}";

    public static final String RISK_UPDATED = "Risk updated: id={}, organizationId={}, score={}, assets={}";

    public static final String RISK_DELETED = "Risk deleted: id={}, organizationId={}";
}
