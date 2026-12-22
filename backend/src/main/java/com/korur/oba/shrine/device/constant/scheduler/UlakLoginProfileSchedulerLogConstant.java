package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the login profile rollout. They name devices and organizations by id only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class UlakLoginProfileSchedulerLogConstant {

    private UlakLoginProfileSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ROLLOUT_STARTING = "Starting the login profile rollout";
    public static final String ROLLOUT_NOT_READ = "Login profile rollout could not read the Macs that need a profile";
    public static final String ROLLOUT_COMPLETED =
            "Login profile rollout completed: listed={}, queued={}, skipped={}, failed={}";
    public static final String ROLLOUT_REFUSED =
            "A login profile could not be sent to a Mac: deviceId={}, organizationId={}, errorCode={}";
    public static final String ROLLOUT_FAILED =
            "A login profile could not be sent to a Mac: deviceId={}, organizationId={}";
}
