package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the required app rollout. They name devices and packages by id only, never an
 * organization, a user or a serial number.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class UlakRequiredAppSchedulerLogConstant {

    private UlakRequiredAppSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ROLLOUT_STARTING = "Starting the required app rollout";
    public static final String ROLLOUT_NOT_READ = "Required app rollout could not read the Macs that miss an app";
    public static final String ROLLOUT_COMPLETED =
            "Required app rollout completed: installs={}, queued={}, skipped={}, failed={}";
    public static final String ROLLOUT_REFUSED =
            "A required app could not be queued for a Mac: deviceId={}, packageId={}, errorCode={}";
    public static final String ROLLOUT_FAILED =
            "A required app could not be queued for a Mac: deviceId={}, packageId={}";
    public static final String STEP_STARTING = "Starting a required app rollout step: step={}";
    public static final String STEP_FINISHED = "Finished a required app rollout step: step={}";
}
