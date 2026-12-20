package com.korur.oba.shrine.device.constant;

/**
 * Request paths, audit names and limits of the organization's managed Macs.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceConstant {

    private DeviceConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    public static final String DEVICES_PATH = "/devices";
    public static final String OWNER_PATH = "/{deviceId}/owner";

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ENTITY_TYPE = "Device";
    public static final String AUDIT_ACTION_OWNER_ASSIGNED = "DEVICE_OWNER_ASSIGNED";
    // The serial names the Mac in the audit trail even after the device row is deleted.
    public static final String AUDIT_FIELD_SERIAL_NUMBER = "serialNumber";
    public static final String AUDIT_FIELD_OWNER_USER_ID = "ownerUserId";

    // ── Limits ──────────────────────────────────────────────────────────────
    // The longest address RFC 5321 allows, and the width of devices.suggested_owner_email.
    public static final int SUGGESTED_OWNER_EMAIL_MAX_LENGTH = 254;
}
