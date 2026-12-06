package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for control requirement link service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceControlRequirementServiceLogConstant {

    private ComplianceControlRequirementServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CONTROL_REQUIREMENTS_SET = "Control requirements replaced: controlId={}, "
            + "organizationId={}, frameworkKey={}, added={}, removed={}";
}
