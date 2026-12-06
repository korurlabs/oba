package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for risk and asset controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRiskControllerLogConstant {

    private ComplianceRiskControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RISK_LIST_REQUEST = "Received request to list risks";
    public static final String RISK_LIST_COMPLETED = "List risks request completed";

    public static final String RISK_CREATE_REQUEST = "Received request to create risk";
    public static final String RISK_CREATE_COMPLETED = "Create risk request completed";

    public static final String RISK_UPDATE_REQUEST = "Received request to update risk";
    public static final String RISK_UPDATE_COMPLETED = "Update risk request completed";

    public static final String RISK_DELETE_REQUEST = "Received request to delete risk";
    public static final String RISK_DELETE_COMPLETED = "Delete risk request completed";

    public static final String RISK_ASSETS_REQUEST = "Received request to set risk assets";
    public static final String RISK_ASSETS_COMPLETED = "Set risk assets request completed";

    public static final String RISK_REQUIREMENTS_REQUEST = "Received request to set risk requirements";
    public static final String RISK_REQUIREMENTS_COMPLETED = "Set risk requirements request completed";

    public static final String RISK_VULNERABILITIES_REQUEST = "Received request to set risk vulnerabilities";
    public static final String RISK_VULNERABILITIES_COMPLETED = "Set risk vulnerabilities request completed";
}
