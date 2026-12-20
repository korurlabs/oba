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
}
