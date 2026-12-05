package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for framework and requirement controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceFrameworkControllerResponseConstant {

    private ComplianceFrameworkControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_FRAMEWORK_LIST_RETRIEVED = "Compliance frameworks retrieved successfully";
    public static final String RESPONSE_REQUIREMENT_LIST_RETRIEVED = "Compliance requirements retrieved successfully";
    public static final String RESPONSE_APPLICABILITY_UPDATED = "Requirement applicability updated successfully";
}
