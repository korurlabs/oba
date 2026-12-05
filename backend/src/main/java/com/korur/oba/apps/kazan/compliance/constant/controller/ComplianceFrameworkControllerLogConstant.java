package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for framework and requirement controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceFrameworkControllerLogConstant {

    private ComplianceFrameworkControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String FRAMEWORK_LIST_REQUEST = "Received request to list compliance frameworks";
    public static final String FRAMEWORK_LIST_COMPLETED = "List compliance frameworks request completed";

    public static final String REQUIREMENT_LIST_REQUEST = "Received request to list compliance requirements";
    public static final String REQUIREMENT_LIST_COMPLETED = "List compliance requirements request completed";

    public static final String APPLICABILITY_REQUEST = "Received request to set requirement applicability";
    public static final String APPLICABILITY_COMPLETED = "Set requirement applicability request completed";
}
