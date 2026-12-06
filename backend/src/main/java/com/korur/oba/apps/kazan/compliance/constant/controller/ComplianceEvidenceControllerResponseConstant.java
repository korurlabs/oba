package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for evidence controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceEvidenceControllerResponseConstant {

    private ComplianceEvidenceControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_EVIDENCE_LIST_RETRIEVED = "Evidence retrieved successfully";
    public static final String RESPONSE_EVIDENCE_CREATED = "Evidence created successfully";
    public static final String RESPONSE_EVIDENCE_UPDATED = "Evidence updated successfully";
    public static final String RESPONSE_EVIDENCE_DELETED = "Evidence deleted successfully";
    public static final String RESPONSE_EVIDENCE_CONTROLS_UPDATED = "Evidence controls updated successfully";
}
