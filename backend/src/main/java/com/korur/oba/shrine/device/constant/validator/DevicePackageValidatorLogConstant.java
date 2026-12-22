package com.korur.oba.shrine.device.constant.validator;

/**
 * Purpose:
 * Log messages of the device package refusals. They name the package id only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DevicePackageValidatorLogConstant {

    private DevicePackageValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PACKAGE_NOT_FOUND = "Refused a device package the organization does not have: packageId={}";
}
