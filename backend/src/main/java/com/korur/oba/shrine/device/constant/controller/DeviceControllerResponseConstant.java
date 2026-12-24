package com.korur.oba.shrine.device.constant.controller;

/**
 * Response message constants for the device controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @updated 2026-12-24
 */
public final class DeviceControllerResponseConstant {

    private DeviceControllerResponseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RESPONSE_DEVICES_RETRIEVED = "Devices retrieved successfully";
    public static final String RESPONSE_DEVICE_RETRIEVED = "Device retrieved successfully";
    public static final String RESPONSE_COMMANDS_RETRIEVED = "Device commands retrieved successfully";
    public static final String RESPONSE_INSTALLED_APPS_RETRIEVED = "Device installed apps retrieved successfully";
    public static final String RESPONSE_PROFILES_RETRIEVED = "Device profile statuses retrieved successfully";
    public static final String RESPONSE_FINDINGS_RETRIEVED = "Device findings retrieved successfully";
    public static final String RESPONSE_OWNER_ASSIGNED = "Device owner assigned successfully";
    public static final String RESPONSE_INVENTORY_REFRESH_QUEUED = "Device inventory refresh queued successfully";
}
