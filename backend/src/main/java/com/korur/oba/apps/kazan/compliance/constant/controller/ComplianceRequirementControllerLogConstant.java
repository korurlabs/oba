package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for requirement controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRequirementControllerLogConstant {

    private ComplianceRequirementControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String REQUIREMENT_LIST_REQUEST = "Received request to list compliance requirements";
    public static final String REQUIREMENT_LIST_COMPLETED = "List compliance requirements request completed";

    public static final String APPLICABILITY_REQUEST = "Received request to set requirement applicability";
    public static final String APPLICABILITY_COMPLETED = "Set requirement applicability request completed";
}
