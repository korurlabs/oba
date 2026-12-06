package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log message constants for control service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceControlServiceLogConstant {

    private ComplianceControlServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CONTROL_CREATED = "Control created: id={}, organizationId={}, key={}, weight={}, "
            + "category={}, outcome={}, status={}";
    public static final String CONTROL_UPDATED = "Control updated: id={}, organizationId={}, scoreEvent={}";
    public static final String CONTROL_OUTCOME_SET = "Control outcome set: id={}, organizationId={}, outcome={}, "
            + "status={}, changed={}";
    public static final String CONTROL_STATUS_SET = "Control status set: id={}, organizationId={}, status={}";
    public static final String CONTROL_DELETED = "Control deleted: id={}, organizationId={}";
}
