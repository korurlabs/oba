package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Response messages of the Mac login settings endpoints.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceLoginSettingsControllerResponseConstant {

    private DeviceLoginSettingsControllerResponseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RESPONSE_SETTINGS_RETRIEVED = "Device login settings retrieved successfully";
    public static final String RESPONSE_SETTINGS_SAVED = "Device login settings saved successfully";
    public static final String RESPONSE_SETTINGS_REMOVED = "Device login settings removed successfully";
}
