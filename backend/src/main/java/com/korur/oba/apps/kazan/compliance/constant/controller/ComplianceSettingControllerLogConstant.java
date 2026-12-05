package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for compliance setting controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceSettingControllerLogConstant {

    private ComplianceSettingControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMPLIANCE_SETTING_GET_REQUEST = "Received request to get compliance settings";
    public static final String COMPLIANCE_SETTING_GET_COMPLETED = "Get compliance settings request completed";

    public static final String COMPLIANCE_SETTING_UPDATE_REQUEST = "Received request to update compliance settings";
    public static final String COMPLIANCE_SETTING_UPDATE_COMPLETED = "Update compliance settings request completed";
}
