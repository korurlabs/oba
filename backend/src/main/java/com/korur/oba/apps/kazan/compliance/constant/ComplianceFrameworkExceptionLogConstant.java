package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Log message constants for framework, requirement, applicability and link
 * exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceFrameworkExceptionLogConstant {

    private ComplianceFrameworkExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String FRAMEWORK_NOT_FOUND = "Compliance framework not found: frameworkKey={}";
    public static final String REQUIREMENT_NOT_FOUND = "Compliance requirement not found: requirementId={}";
    public static final String JUSTIFICATION_REQUIRED = "Justification required to set a requirement not "
            + "applicable: requirementId={}, organizationId={}";
    public static final String REQUIREMENTS_NOT_IN_FRAMEWORK = "Requirements not in framework: frameworkKey={}, "
            + "requirementIds={}, controlId={}, organizationId={}";
}
