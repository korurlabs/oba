package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for requirement applicability service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceApplicabilityServiceLogConstant {

    private ComplianceApplicabilityServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String APPLICABILITY_SET = "Requirement applicability set: requirementId={}, "
            + "organizationId={}, applicable={}";
}
