package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Response message constants for control controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceControlControllerResponseConstant {

    private ComplianceControlControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_CONTROL_LIST_RETRIEVED = "Controls retrieved successfully";
    public static final String RESPONSE_CONTROL_CREATED = "Control created successfully";
    public static final String RESPONSE_CONTROL_UPDATED = "Control updated successfully";
    public static final String RESPONSE_CONTROL_OUTCOME_UPDATED = "Control outcome updated successfully";
    public static final String RESPONSE_CONTROL_STATUS_UPDATED = "Control status updated successfully";
    public static final String RESPONSE_CONTROL_REQUIREMENTS_UPDATED = "Control requirements updated successfully";
    public static final String RESPONSE_CONTROL_ASSETS_UPDATED = "Control assets updated successfully";
    public static final String RESPONSE_CONTROL_DELETED = "Control deleted successfully";
}
