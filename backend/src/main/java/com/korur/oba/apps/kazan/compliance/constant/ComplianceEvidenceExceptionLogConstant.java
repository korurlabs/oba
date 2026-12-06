package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Log message constants for evidence exception paths.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceEvidenceExceptionLogConstant {

    private ComplianceEvidenceExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for evidence the organization does not have.
     */
    public static final String EVIDENCE_NOT_FOUND = "Evidence not found: evidenceId={}, organizationId={}";

    /**
     * Log message for evidence no organization has, read for an attachment access check.
     */
    public static final String EVIDENCE_NOT_FOUND_BY_ID = "Evidence not found: evidenceId={}";

    /**
     * Log message for source IDs that do not match the type.
     */
    public static final String EVIDENCE_SOURCE_MISMATCH = "Evidence source does not match the type: type={}, "
            + "pullRequestId={}, ticketId={}, backupRunId={}";

    /**
     * Log message for a source that is not of the organization.
     */
    public static final String EVIDENCE_SOURCE_NOT_FOUND = "Evidence source not found: type={}, sourceId={}, "
            + "organizationId={}";

    /**
     * Log message for a validity end before the collection date.
     */
    public static final String EVIDENCE_VALIDITY_INVALID = "Evidence valid until before collected at: collectedAt={}, "
            + "validUntil={}";

    /**
     * Log message for control IDs that are no control of the organization.
     */
    public static final String EVIDENCE_CONTROLS_NOT_FOUND = "Controls not found: controlIds={}, organizationId={}";
}
