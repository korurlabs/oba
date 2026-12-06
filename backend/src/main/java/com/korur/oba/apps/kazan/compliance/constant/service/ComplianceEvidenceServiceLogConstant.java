package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for the evidence command service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceEvidenceServiceLogConstant {

    private ComplianceEvidenceServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String EVIDENCE_CREATED = "Evidence created: id={}, organizationId={}, key={}, type={}";

    public static final String EVIDENCE_UPDATED = "Evidence updated: id={}, organizationId={}, type={}";

    public static final String EVIDENCE_DELETED = "Evidence deleted: id={}, organizationId={}";

    public static final String EVIDENCE_CONTROLS_SET = "Evidence controls set: evidenceId={}, organizationId={}, "
            + "controls={}";
}
