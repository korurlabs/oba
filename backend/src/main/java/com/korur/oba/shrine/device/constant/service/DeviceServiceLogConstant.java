package com.korur.oba.shrine.device.constant.service;

/**
 * Log messages of a device's owner. They name ids only, never the email the Mac reports, because that is
 * personal data of whoever uses the Mac.
 */
public final class DeviceServiceLogConstant {

    private DeviceServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String OWNER_ASSIGNING = "Assigning device owner: deviceId={}, ownerUserId={}";
    public static final String OWNER_ASSIGNED = "Assigned device owner: deviceId={}, ownerUserId={}, actorId={}";
    public static final String SUGGESTED_OWNER_RECORDING = "Recording the owner the Mac reports: deviceId={}";
    public static final String SUGGESTED_OWNER_RECORDED =
            "Recorded the owner the Mac reports: deviceId={}, suggested={}";
    public static final String MAPPING_LIST = "Mapping device list rows: count={}";
    public static final String LIST_MAPPED = "Mapped device list rows: count={}, owners={}";
    public static final String MAPPING_ASSET_ENTRIES = "Mapping device asset entries: count={}";
    public static final String ASSET_ENTRIES_MAPPED = "Mapped device asset entries: count={}";
    public static final String MAPPING_POSTURE_ENTRIES = "Mapping device posture entries: count={}";
    public static final String POSTURE_ENTRIES_MAPPED = "Mapped device posture entries: count={}";
    public static final String MAPPING_OWNER = "Mapping device owner: deviceId={}";
    public static final String OWNER_MAPPED = "Mapped device owner: deviceId={}, owned={}";
    public static final String MAPPING_DETAIL = "Mapping device detail: deviceId={}";
    public static final String DETAIL_MAPPED = "Mapped device detail: deviceId={}, enrolled={}";
    public static final String MAPPING_COMMANDS = "Mapping device commands: count={}";
    public static final String COMMANDS_MAPPED = "Mapped device commands: count={}, requesters={}";
    public static final String MAPPING_INSTALLED_APPS = "Mapping device installed apps: count={}";
    public static final String INSTALLED_APPS_MAPPED = "Mapped device installed apps: count={}";
    public static final String MAPPING_INSTALLED_APP_ENTRIES = "Mapping installed app versions: count={}";
    public static final String INSTALLED_APP_ENTRIES_MAPPED = "Mapped installed app versions: count={}";
    public static final String STEP_STARTING = "Starting a device mapping step: step={}";
    public static final String STEP_FINISHED = "Finished a device mapping step: step={}";
}
