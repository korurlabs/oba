package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceEvidenceController} writes when
 * an evidence request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the evidence endpoints free of inline string literals, and gives every
 * endpoint a matching request and completion line so a request can be traced from
 * start to end. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceControllerLogConstant {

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
    private ComplianceEvidenceControllerLogConstant() {
    }

    // Logged when an evidence list request arrives.
    public static final String EVIDENCE_LIST_REQUEST = "Received request to list evidence";

    // Logged when an evidence list request completes.
    public static final String EVIDENCE_LIST_COMPLETED = "List evidence request completed";

    // Logged when an evidence create request arrives.
    public static final String EVIDENCE_CREATE_REQUEST = "Received request to create evidence";

    // Logged when an evidence create request completes.
    public static final String EVIDENCE_CREATE_COMPLETED = "Create evidence request completed";

    // Logged when an evidence update request arrives.
    public static final String EVIDENCE_UPDATE_REQUEST = "Received request to update evidence";

    // Logged when an evidence update request completes.
    public static final String EVIDENCE_UPDATE_COMPLETED = "Update evidence request completed";

    // Logged when an evidence delete request arrives.
    public static final String EVIDENCE_DELETE_REQUEST = "Received request to delete evidence";

    // Logged when an evidence delete request completes.
    public static final String EVIDENCE_DELETE_COMPLETED = "Delete evidence request completed";

    // Logged when a request to replace the controls an evidence item supports arrives.
    public static final String EVIDENCE_CONTROLS_REQUEST = "Received request to set evidence controls";

    // Logged when a request to replace the controls an evidence item supports completes.
    public static final String EVIDENCE_CONTROLS_COMPLETED = "Set evidence controls request completed";
}
