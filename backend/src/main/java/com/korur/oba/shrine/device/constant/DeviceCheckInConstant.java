package com.korur.oba.shrine.device.constant;

/**
 * Audit names of the enrollment transitions a Mac's check-in makes. A Mac has no user, so these audit
 * rows carry no actor; the enrollment id names the Mac's identity.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceCheckInConstant {

    private DeviceCheckInConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String AUDIT_ENTITY_TYPE = "DeviceEnrollment";
    public static final String AUDIT_ACTION_AUTHENTICATED = "DEVICE_ENROLLMENT_AUTHENTICATED";
    public static final String AUDIT_ACTION_ACTIVATED = "DEVICE_ENROLLMENT_ACTIVATED";
    public static final String AUDIT_ACTION_CHECKED_OUT = "DEVICE_ENROLLMENT_CHECKED_OUT";
    public static final String AUDIT_ACTION_REMOVED = "DEVICE_ENROLLMENT_REMOVED";
    public static final String AUDIT_ACTION_ENDED = "DEVICE_ENROLLMENT_ENDED";
    public static final String AUDIT_ACTION_VOIDED = "DEVICE_ENROLLMENT_VOIDED";

    public static final String AUDIT_FIELD_STATUS = "status";
    public static final String AUDIT_FIELD_DEVICE_ID = "deviceId";
    public static final String AUDIT_FIELD_DEACTIVATION_REASON = "deactivationReason";
}
