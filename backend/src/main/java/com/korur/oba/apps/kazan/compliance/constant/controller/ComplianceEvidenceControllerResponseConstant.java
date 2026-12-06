package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceEvidenceController} returns in
 * the standard response after an evidence request succeeds.
 *
 * Bigger picture:
 * Keeps the evidence endpoints free of inline string literals, so every success message
 * of the evidence register is defined in one place. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceControllerResponseConstant {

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
    private ComplianceEvidenceControllerResponseConstant() {
    }

    // Returned with the evidence list.
    public static final String RESPONSE_EVIDENCE_LIST_RETRIEVED = "Evidence retrieved successfully";

    // Returned after an evidence item is created.
    public static final String RESPONSE_EVIDENCE_CREATED = "Evidence created successfully";

    // Returned after an evidence item is updated.
    public static final String RESPONSE_EVIDENCE_UPDATED = "Evidence updated successfully";

    // Returned after an evidence item is deleted.
    public static final String RESPONSE_EVIDENCE_DELETED = "Evidence deleted successfully";

    // Returned after the controls an evidence item supports are replaced.
    public static final String RESPONSE_EVIDENCE_CONTROLS_UPDATED = "Evidence controls updated successfully";
}
