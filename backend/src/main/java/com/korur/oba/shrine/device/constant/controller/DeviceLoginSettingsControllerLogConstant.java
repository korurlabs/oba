package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Log messages of the Mac login settings endpoints.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceLoginSettingsControllerLogConstant {

    private DeviceLoginSettingsControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SETTINGS_GET_REQUEST = "Received request to get the device login settings";
    public static final String SETTINGS_GET_COMPLETED = "Get device login settings request completed: issuer={}";
    public static final String SETTINGS_SAVE_REQUEST =
            "Received request to save the device login settings: issuer={}, teamId={}";
    public static final String SETTINGS_SAVE_COMPLETED = "Save device login settings request completed";
    public static final String SETTINGS_REMOVE_REQUEST = "Received request to remove the device login settings";
    public static final String SETTINGS_REMOVE_COMPLETED = "Remove device login settings request completed";
}
