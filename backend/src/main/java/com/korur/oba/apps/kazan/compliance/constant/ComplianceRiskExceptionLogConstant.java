package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Log message constants for risk exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceRiskExceptionLogConstant {

    private ComplianceRiskExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for a risk the organization does not have.
     */
    public static final String RISK_NOT_FOUND = "Risk not found: riskId={}, organizationId={}";

    /**
     * Log message for approval fields that do not match the approval.
     */
    public static final String RISK_APPROVAL_INCONSISTENT = "Risk approval inconsistent: approval={}, approvedOn={}, "
            + "approversGiven={}";

    /**
     * Log message for an acceptance without a justification.
     */
    public static final String RISK_ACCEPTANCE_JUSTIFICATION_MISSING = "R"
            + "isk acceptance without justification: treatment={}";

    /**
     * Log message for vulnerability IDs that are no live vulnerability of the organization.
     */
    public static final String RISK_VULNERABILITIES_NOT_FOUND = "Vulnerabilities not found: vulnerabilityIds={}, "
            + "organizationId={}";

    /**
     * Log message for requirement IDs that are no requirement of the named framework.
     */
    public static final String RISK_REQUIREMENTS_NOT_IN_FRAMEWORK = "Requirements not in framework: frameworkKey={}, "
            + "requirementIds={}, riskId={}, organizationId={}";
}
