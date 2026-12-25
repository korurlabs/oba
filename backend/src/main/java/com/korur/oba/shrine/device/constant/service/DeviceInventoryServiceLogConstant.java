package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the device inventory. They name ids, kinds and counts, never a reported value or
 * the recovery key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
public final class DeviceInventoryServiceLogConstant {

    private DeviceInventoryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String INVENTORY_QUEUEING = "Queueing device inventory: deviceId={}";
    public static final String INVENTORY_QUEUED = "Queued device inventory: deviceId={}, enrollmentId={}, queued={}";
    public static final String INVENTORY_SKIPPED =
            "Skipped device inventory, the device is gone or not under management: deviceId={}";
    public static final String INVENTORY_REFRESHING = "Refreshing device inventory on request: deviceId={}";
    public static final String INVENTORY_REFRESHED = "Refreshed device inventory on request: deviceId={}, queued={}";
    public static final String INVENTORY_RECORDING = "Recording device inventory: deviceId={}, kind={}";
    public static final String INVENTORY_RECORDED = "Recorded device inventory: deviceId={}, kind={}, fields={}";
    public static final String SERIAL_NUMBER_MISMATCH =
            "Mac reported another serial number than it enrolled with; the stored one is kept: deviceId={}";
    public static final String INSTALLED_APPS_RECORDING = "Recording installed apps: deviceId={}, listed={}";
    public static final String INSTALLED_APPS_RECORDED =
            "Recorded installed apps: deviceId={}, removed={}, stored={}, leftOut={}";
    public static final String PROFILE_LIST_RECORDED =
            "Recorded installed profiles: deviceId={}, stored={}, leftOut={}";
    public static final String STEP_STARTING = "Starting a device inventory step: step={}";
    public static final String STEP_FINISHED = "Finished a device inventory step: step={}";
    public static final String INSTALLED_APPS_LISTING = "Listing installed apps: deviceId={}, page={}, amount={}";
    public static final String INSTALLED_APPS_LISTED = "Listed installed apps: deviceId={}, count={}, total={}";
    public static final String APP_VERSIONS_LISTING = "Listing installed app versions of the Macs: bundles={}";
    public static final String APP_VERSIONS_LISTED = "Listed installed app versions of the Macs: bundles={}, apps={}";
    public static final String REPORTING_DEVICES_LISTING = "Listing the Macs that listed their installed apps";
    public static final String REPORTING_DEVICES_LISTED = "Listed the Macs that listed their installed apps: count={}";
    public static final String UPDATE_STATE_STEP_STARTING = "Starting a device update state step: step={}, deviceId={}";
    public static final String UPDATE_STATE_STEP_FINISHED =
            "Finished a device update state step: step={}, deviceId={}, result={}";
}
