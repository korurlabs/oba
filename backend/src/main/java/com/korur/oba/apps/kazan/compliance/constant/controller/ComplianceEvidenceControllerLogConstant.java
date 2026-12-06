package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Log message constants for evidence controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceEvidenceControllerLogConstant {

    private ComplianceEvidenceControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String EVIDENCE_LIST_REQUEST = "Received request to list evidence";
    public static final String EVIDENCE_LIST_COMPLETED = "List evidence request completed";

    public static final String EVIDENCE_CREATE_REQUEST = "Received request to create evidence";
    public static final String EVIDENCE_CREATE_COMPLETED = "Create evidence request completed";

    public static final String EVIDENCE_UPDATE_REQUEST = "Received request to update evidence";
    public static final String EVIDENCE_UPDATE_COMPLETED = "Update evidence request completed";

    public static final String EVIDENCE_DELETE_REQUEST = "Received request to delete evidence";
    public static final String EVIDENCE_DELETE_COMPLETED = "Delete evidence request completed";

    public static final String EVIDENCE_CONTROLS_REQUEST = "Received request to set evidence controls";
    public static final String EVIDENCE_CONTROLS_COMPLETED = "Set evidence controls request completed";
}
