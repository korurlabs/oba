package com.korur.oba.shrine.device.constant.service;

/**
 * Log messages for writing enrollments. They name ids and counts, never a serial, UDID or fingerprint.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceEnrollmentServiceLogConstant {

    private DeviceEnrollmentServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ISSUANCE_RECORDING = "Recording an issued identity for enrollment request {}";
    public static final String DEVICE_CREATED = "Created device {} in organization {} for its first enrollment";
    public static final String ISSUANCE_RECORDED =
            "Recorded PENDING enrollment {} of device {}: requests closed={}";
    public static final String ENROLLMENT_REQUEST_OPENING = "Opening an enrollment request in organization {}";
    public static final String ENROLLMENT_REQUEST_REUSED = "Handed out live enrollment request {} again";
    public static final String ENROLLMENT_REQUEST_CREATED = "Created enrollment request {} in organization {}";
    public static final String ENROLLMENT_REQUEST_OPENED = "Opened an enrollment request in organization {}";
}
