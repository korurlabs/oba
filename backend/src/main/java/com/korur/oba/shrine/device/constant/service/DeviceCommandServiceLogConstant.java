package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the device command queue. They name ids and the request type, never the payload,
 * which can carry secrets of the Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceCommandServiceLogConstant {

    private DeviceCommandServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMMAND_QUEUEING = "Queueing device command: deviceId={}, requestType={}";
    public static final String COMMAND_QUEUED =
            "Queued device command: commandUuid={}, deviceId={}, enrollmentId={}, requestType={}";
    public static final String COMMAND_HISTORY_READING = "Reading device command history: deviceId={}";
    public static final String COMMAND_HISTORY_READ = "Read device command history: deviceId={}, commands={}";
}
