package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Log messages written just before a device rule refuses a request. Each names the ids of the
 * refusal, so a probe for another tenant's device shows in the logs while the response names nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceExceptionLogConstant {

    private DeviceExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /** A device the organization does not have: missing, deleted or of another organization. */
    public static final String DEVICE_NOT_FOUND = "Device not found: id={}, organizationId={}";
    public static final String DEVICE_PROFILE_NOT_FOUND = "Device profile not found: id={}, organizationId={}";

    /** A command refused because the device has no ACTIVE enrollment to send it to. */
    public static final String DEVICE_NOT_ENROLLED = "Device has no active enrollment: id={}, organizationId={}";

    /** An owner refused because the user is not an active person of the device's organization. */
    public static final String DEVICE_OWNER_NOT_FOUND = "Device owner not found: userId={}, organizationId={}";

    /** An issuance refused because its enrollment request is gone, expired or was already used. */
    public static final String ENROLLMENT_REQUEST_CLOSED =
            "Enrollment request is not open for issuance: id={}, organizationId={}";
}
