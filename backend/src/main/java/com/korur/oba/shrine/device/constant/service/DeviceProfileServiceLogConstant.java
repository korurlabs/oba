package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of device profile storage and delivery. They name ids, identifiers and versions only,
 * never the profile content or the signed bytes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class DeviceProfileServiceLogConstant {

    private DeviceProfileServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROFILE_SAVING = "Saving device profile: identifier={}";
    public static final String PROFILE_UNCHANGED = "Device profile unchanged, version kept: profileId={}, version={}";
    public static final String PROFILE_SAVED = "Saved device profile: profileId={}, identifier={}, version={}";
    public static final String PROFILE_SAVE_FINISHED = "Finished saving device profile: profileId={}, version={}";
    public static final String STEP_STARTING = "Starting a device profile step: step={}";
    public static final String STEP_FINISHED = "Finished a device profile step: step={}";
    public static final String PROFILE_INSTALLING = "Queueing InstallProfile: deviceId={}, profileId={}";
    public static final String PROFILE_REMOVING = "Queueing RemoveProfile: deviceId={}, profileId={}";
    public static final String PROFILE_COMMAND_QUEUED =
            "Queued profile command: deviceId={}, profileId={}, commandId={}, status={}, targetVersion={}";
    public static final String PROFILE_RESULT_RECORDING = "Recording command answer: commandId={}, type={}, status={}";
    public static final String PROFILE_RESULT_HANDLED = "Handled a device command answer: commandId={}, rowMoved={}";
    public static final String PROFILE_RESULT_SUPERSEDED =
            "Profile command answer ignored, a newer command decides: commandId={}, commandStatus={}";
    public static final String PROFILE_RESULT_RECORDED =
            "Recorded profile command answer: commandId={}, profileId={}, status={}, installedVersion={}";
}
