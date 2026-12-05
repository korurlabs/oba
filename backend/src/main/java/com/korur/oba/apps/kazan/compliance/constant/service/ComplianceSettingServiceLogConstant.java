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
    public static final String CONTROL_KEY_PREFIX_CHANGED = "Control key prefix changed: organizationId={}, "
            + "oldPrefix={}, newPrefix={}";
}
