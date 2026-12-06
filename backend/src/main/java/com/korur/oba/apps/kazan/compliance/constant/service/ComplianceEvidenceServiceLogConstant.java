package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link
 * com.korur.oba.apps.kazan.compliance.service.impl.ComplianceEvidenceServiceImpl} writes after a write to the
 * evidence register.
 *
 * Bigger picture:
 * Evidence is what an auditor checks, so each create, update, delete and control replace is logged with the item
 * and the organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceServiceLogConstant {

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
    private ComplianceEvidenceServiceLogConstant() {
    }

    // Logged after a new evidence item is saved with its key.
    public static final String EVIDENCE_CREATED = "Evidence created: id={}, organizationId={}, key={}, type={}";

    // Logged after an evidence item is saved with its new fields.
    public static final String EVIDENCE_UPDATED = "Evidence updated: id={}, organizationId={}, type={}";

    // Logged after an evidence item is marked deleted.
    public static final String EVIDENCE_DELETED = "Evidence deleted: id={}, organizationId={}";

    // Logged after the controls an evidence item proves are replaced.
    public static final String EVIDENCE_CONTROLS_SET = "Evidence controls set: evidenceId={}, organizationId={}, "
            + "controls={}, added={}, removed={}";
}
