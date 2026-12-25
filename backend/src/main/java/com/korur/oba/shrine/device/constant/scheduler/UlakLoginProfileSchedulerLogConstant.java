package com.korur.oba.shrine.device.constant.scheduler;

/**
 * Purpose:
 * Log messages of the login profile rollout. They name a device by its id only.
 *
 * Bigger picture:
 * A registration token lets one Mac join the organization's login, so no message carries it, and none carries a
 * serial number or an organization id.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class UlakLoginProfileSchedulerLogConstant {

    private UlakLoginProfileSchedulerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ROLLOUT_STARTING = "Starting the login profile rollout";
    public static final String APP_LISTS_NOT_READ =
            "Login profile rollout could not read the Macs to ask for their apps";
    public static final String APP_LISTS_COMPLETED =
            "Asked Macs for their apps: listed={}, commandsQueued={}, failed={}";
    public static final String APP_LIST_FAILED =
            "A Mac could not be asked for its apps: deviceId={}";
    public static final String APP_LIST_REFUSED =
            "A Mac could not be asked for its apps: deviceId={}, errorCode={}";
    public static final String ROLLOUT_NOT_READ = "Login profile rollout could not read the Macs that need a profile";
    public static final String ROLLOUT_COMPLETED =
            "Login profile rollout completed: listed={}, queued={}, skipped={}, failed={}";
    public static final String ROLLOUT_REFUSED =
            "A login profile could not be sent to a Mac: deviceId={}, errorCode={}";
    public static final String ROLLOUT_FAILED =
            "A login profile could not be sent to a Mac: deviceId={}";
    public static final String ROLLOUT_ORGANIZATION_SKIPPED =
            "Login profile rollout skips the token request for the other Macs of the organization of device {}";
    public static final String ROLLOUT_STOPPED =
            "Login profile rollout stopped: the login server cannot serve any Mac: deviceId={}, errorCode={}";
    public static final String STEP_STARTING = "Starting a login profile rollout step: step={}";
    public static final String STEP_FINISHED = "Finished a login profile rollout step: step={}";
}
