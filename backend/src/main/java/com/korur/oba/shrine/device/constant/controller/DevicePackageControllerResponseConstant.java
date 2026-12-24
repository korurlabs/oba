package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Response messages of the device package controller.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DevicePackageControllerResponseConstant {

    private DevicePackageControllerResponseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RESPONSE_REQUIRED_APP_SAVED = "Required app registered successfully";
    public static final String RESPONSE_REQUIRED_APPS_RETRIEVED = "Required apps retrieved successfully";
    public static final String RESPONSE_REQUIRED_APP_STOPPED = "App is no longer required";
}
