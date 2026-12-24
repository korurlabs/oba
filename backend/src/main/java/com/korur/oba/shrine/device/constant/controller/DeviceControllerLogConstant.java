package com.korur.oba.shrine.device.constant.controller;

/**
 * Log message constants for the device controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @updated 2026-12-24
 */
public final class DeviceControllerLogConstant {

    private DeviceControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String LIST_REQUEST = "Received request to list devices";
    public static final String LIST_COMPLETED = "List devices request completed: count={}";
    public static final String DETAIL_REQUEST = "Received request to get device {}";
    public static final String DETAIL_COMPLETED = "Get device {} request completed";
    public static final String COMMANDS_REQUEST = "Received request to list the commands of device {}";
    public static final String COMMANDS_COMPLETED = "List the commands of device {} request completed: count={}";
    public static final String INSTALLED_APPS_REQUEST = "Received request to list the installed apps of device {}";
    public static final String INSTALLED_APPS_COMPLETED =
            "List the installed apps of device {} request completed: count={}";
    public static final String PROFILES_REQUEST = "Received request to list the profile statuses of device {}";
    public static final String PROFILES_COMPLETED =
            "List the profile statuses of device {} request completed: count={}";
    public static final String FINDINGS_REQUEST = "Received request to list the open findings of {} devices";
    public static final String FINDINGS_COMPLETED = "List the open findings of devices request completed: count={}";
    public static final String DEVICE_FINDINGS_REQUEST = "Received request to get the open findings of device {}";
    public static final String DEVICE_FINDINGS_COMPLETED =
            "Get the open findings of device {} request completed: count={}";
    public static final String OWNER_ASSIGN_REQUEST = "Received request to assign the owner of device {}";
    public static final String OWNER_ASSIGN_COMPLETED = "Assign the owner of device {} request completed";
    public static final String REFRESH_REQUEST = "Received request to refresh the inventory of device {}";
    public static final String REFRESH_COMPLETED = "Refresh the inventory of device {} request completed, queued={}";
}
