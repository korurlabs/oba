package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for applicability and control link service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceFrameworkServiceLogConstant {

    private ComplianceFrameworkServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String APPLICABILITY_SET = "Requirement applicability set: requirementId={}, "
            + "organizationId={}, applicable={}";
    public static final String CONTROL_REQUIREMENTS_SET = "Control requirements replaced: controlId={}, "
            + "organizationId={}, frameworkKey={}, added={}, removed={}";
}
