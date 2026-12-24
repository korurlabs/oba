package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Log messages of the device package controller. They name identifiers, versions and ids only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DevicePackageControllerLogConstant {

    private DevicePackageControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String REQUIRED_APP_SAVE_REQUEST =
            "Received request to register a required app: identifier={}, bundleVersion={}";
    public static final String REQUIRED_APP_SAVE_COMPLETED = "Register required app request completed: packageId={}";
    public static final String REQUIRED_APPS_LIST_REQUEST = "Received request to list the required apps";
    public static final String REQUIRED_APPS_LIST_COMPLETED = "List required apps request completed: count={}";
    public static final String REQUIRED_APP_STOP_REQUEST =
            "Received request to stop requiring an app: packageId={}";
    public static final String REQUIRED_APP_STOP_COMPLETED =
            "Stop requiring app request completed: packageId={}";
}
