package com.korur.oba.shrine.device.constant.controller;

/**
 * Log messages of the lock and erase endpoints. They name the device, never the serial, reason, message
 * or PIN.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DeviceActionControllerLogConstant {

    private DeviceActionControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String LOCK_REQUEST = "Request to lock device: deviceId={}";
    public static final String LOCK_COMPLETED = "Queued device lock: deviceId={}";
    public static final String ERASE_REQUEST = "Request to erase device: deviceId={}";
    public static final String ERASE_COMPLETED = "Queued device erase: deviceId={}";
}
