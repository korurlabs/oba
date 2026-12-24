package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Log messages of the device baseline controller. They name flags only, never a user.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceBaselineControllerLogConstant {

    private DeviceBaselineControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String GET_REQUEST = "Received request to get the device baseline";
    public static final String GET_COMPLETED = "Get device baseline request completed";
    public static final String UPDATE_REQUEST = "Received request to update the device baseline";
    public static final String UPDATE_COMPLETED = "Update device baseline request completed";
}
