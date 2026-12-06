package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages written on the exception paths of frameworks, requirements,
 * applicability and control links.
 *
 * Bigger picture:
 * Used by the compliance validators and the applicability service before they throw,
 * so every refusal leaves a log line with the IDs needed to trace it. Final with a private constructor, since it
 * only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceFrameworkExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceFrameworkExceptionLogConstant() {
    }

    // Logged when a request names a framework key that does not exist.
    public static final String FRAMEWORK_NOT_FOUND = "Compliance framework not found: frameworkKey={}";

    // Logged when a request names a requirement ID that does not exist.
    public static final String REQUIREMENT_NOT_FOUND = "Compliance requirement not found: requirementId={}";

    // Logged when an applicability row seen by the insert was deleted before the save could lock it.
    public static final String APPLICABILITY_ROW_VANISHED = "Applicability row deleted before it could be locked: "
            + "requirementId={}, organizationId={}";

    // Logged when a requirement is set not applicable without the justification a Statement of Applicability needs.
    public static final String JUSTIFICATION_REQUIRED = "Justification required to set a requirement not "
            + "applicable: requirementId={}, organizationId={}";

    // Logged when a link replace names requirements of another framework than the one in the request.
    public static final String REQUIREMENTS_NOT_IN_FRAMEWORK = "Requirements not in framework: frameworkKey={}, "
            + "requirementIds={}, controlId={}, organizationId={}";
}
