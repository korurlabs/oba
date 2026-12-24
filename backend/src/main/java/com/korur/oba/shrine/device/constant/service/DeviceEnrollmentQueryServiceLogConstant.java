package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the reads of device enrollments. They name ids and counts, never a certificate or
 * a push token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceEnrollmentQueryServiceLogConstant {

    private DeviceEnrollmentQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String OPEN_ENROLLMENT_CHECKING = "Checking for an open device enrollment";
    public static final String OPEN_ENROLLMENT_CHECKED = "Checked for an open device enrollment: found={}";
    public static final String ACTIVE_ENROLLMENT_FINDING = "Finding the active enrollment: deviceId={}";
    public static final String ACTIVE_ENROLLMENT_FOUND = "Found the active enrollment: deviceId={}, found={}";
    public static final String DUE_INVENTORY_LISTING =
            "Listing enrollments due for inventory: askedBefore={}, limit={}";
    public static final String DUE_INVENTORY_LISTED = "Listed enrollments due for inventory: due={}";
    public static final String SIGNER_ENROLLMENT_FINDING = "Finding the enrollment of identity certificate {}";
    public static final String SIGNER_ENROLLMENT_FOUND = "Found the enrollment of an identity certificate: found={}";
    public static final String LIVE_REQUEST_FINDING = "Finding a live enrollment request of organization {}";
    public static final String LIVE_REQUEST_FOUND = "Found a live enrollment request of organization {}: {}";
    public static final String EXPIRING_LISTING = "Listing ACTIVE enrollments ending before {} without a renewal";
    public static final String EXPIRING_LISTED = "Listed ACTIVE enrollments ending before {} without a renewal: {}";
}
