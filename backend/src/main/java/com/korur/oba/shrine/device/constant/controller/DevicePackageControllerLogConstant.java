package com.korur.oba.shrine.device.constant.controller;

/**
 * Purpose:
 * Log messages of the device package controller. They name versions and ids only.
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

    public static final String COMPANY_PORTAL_SAVE_REQUEST = "Received request to register Company Portal: bundleVersion={}";
    public static final String COMPANY_PORTAL_SAVE_COMPLETED = "Register Company Portal request completed: packageId={}";
}
