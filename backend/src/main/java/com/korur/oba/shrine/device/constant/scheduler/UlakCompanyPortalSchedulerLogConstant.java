package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the Company Portal rollout. They name devices and organizations by id only, never a serial
 * number.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class UlakCompanyPortalSchedulerLogConstant {

    private UlakCompanyPortalSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ROLLOUT_STARTING = "Starting the Company Portal rollout";
    public static final String ROLLOUT_NOT_READ = "Company Portal rollout could not read the Macs that need it";
    public static final String ROLLOUT_COMPLETED =
            "Company Portal rollout completed: macs={}, queued={}, skipped={}, failed={}";
    public static final String ROLLOUT_REFUSED =
            "Company Portal could not be queued for a Mac: deviceId={}, organizationId={}, errorCode={}";
    public static final String ROLLOUT_FAILED = "Company Portal could not be queued for a Mac: deviceId={}, organizationId={}";
}
