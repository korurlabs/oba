package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for compliance setting service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceSettingServiceLogConstant {

    private ComplianceSettingServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CONTROL_NUMBER_ISSUED = "Control number issued: organizationId={}, number={}";
    public static final String RISK_NUMBER_ISSUED = "Risk number issued: organizationId={}, number={}";
    public static final String ASSET_NUMBER_ISSUED = "Asset number issued: organizationId={}, number={}";
    public static final String EVIDENCE_NUMBER_ISSUED = "Evidence number issued: organizationId={}, number={}";
    public static final String RISK_KEY_PREFIX_CHANGED = "Risk key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";
    public static final String ASSET_KEY_PREFIX_CHANGED = "Asset key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";
    public static final String EVIDENCE_KEY_PREFIX_CHANGED = "Evidence key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";
    public static final String CONTROL_KEY_PREFIX_CHANGED = "Control key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";
}
