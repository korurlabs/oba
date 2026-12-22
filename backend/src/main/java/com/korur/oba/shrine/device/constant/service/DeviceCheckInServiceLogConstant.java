package com.korur.oba.shrine.device.constant.service;

/**
 * Log messages of the check-in service. They give ids, message types and statuses, never a push token,
 * push magic or serial number.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceCheckInServiceLogConstant {

    private DeviceCheckInServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECK_IN_RECEIVED = "Handling a device check-in: enrollmentId={}, messageType={}";
    public static final String CHECK_IN_HANDLED =
            "Handled a device check-in: enrollmentId={}, messageType={}, enrollmentStatus={}";
    public static final String ENROLLMENT_PROMOTED =
            "Promoted a device enrollment: enrollmentId={}, previousEnrollmentId={}, reason={}";
    public static final String MANAGEMENT_ENDED = "Ended a device's management: enrollmentId={}, reason={}, "
            + "voidedEnrollments={}, canceledCommands={}";
    public static final String DECLARATIVE_MANAGEMENT_ANSWERED =
            "Answered a declarative management check-in: enrollmentId={}, endpoint={}";
    public static final String CONNECT_RECEIVED =
            "Handling a device connect: enrollmentId={}, status={}, commandUuid={}";
    public static final String CONNECT_HANDLED =
            "Handled a device connect: enrollmentId={}, status={}, reportedCommandUuid={}, commandSent={}";
    public static final String COMMAND_STATUS_RECORDED =
            "Recorded a command status: commandUuid={}, requestType={}, commandStatus={}";
    public static final String COMMAND_SENT = "Sent a command to a device: commandUuid={}, requestType={}";
    public static final String COMMAND_PAYLOAD_UNDECRYPTABLE =
            "Could not decrypt the stored payload or PIN of a device command: commandUuid={}";
    public static final String COMMAND_PAYLOAD_UNREADABLE = "Ended a device command whose stored payload is "
            + "unreadable: commandUuid={}, requestType={}, enrollmentId={}";
    public static final String ROTATED_KEY_RECORDING = "Checking a report for a rotated FileVault key: commandUuid={}";
    public static final String ROTATED_KEY_RECORDED =
            "Checked a report for a rotated FileVault key: commandUuid={}, escrowed={}";
    public static final String ROTATED_KEY_MISSING = "An acknowledged FileVault key rotation returned no new key; "
            + "the escrow keeps the replaced key: commandUuid={}, deviceId={}";
    public static final String STEP_STARTING = "Starting a device check-in step: step={}, enrollmentId={}";
    public static final String STEP_FINISHED = "Finished a device check-in step: step={}, enrollmentId={}";
}
