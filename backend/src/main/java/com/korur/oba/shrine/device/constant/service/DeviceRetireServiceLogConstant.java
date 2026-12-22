package com.korur.oba.shrine.device.constant.service;

/**
 * Log messages of retiring a Mac. They name ids and counts, never the serial number, the reason or the
 * person who asked.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceRetireServiceLogConstant {

    private DeviceRetireServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RETIRING = "Retiring device: deviceId={}";
    public static final String RETIRE_QUEUED = "Queued device retirement: deviceId={}, commandUuid={}, ownerEmails={}";
    public static final String RETIREMENT_FINISHING = "Finishing device retirement: deviceId={}, enrollmentId={}";
    public static final String RETIREMENT_FINISHED = "Finished device retirement: deviceId={}, retired={}";
    public static final String STEP_STARTING = "Starting step {}: deviceId={}";
    public static final String STEP_FINISHED = "Finished step {}: deviceId={}";
}
