package com.korur.oba.shrine.device.constant.validator;

/**
 * Purpose:
 * Log messages of the device baseline rules.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceBaselineValidatorLogConstant {

    private DeviceBaselineValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String VERSION_OUTDATED =
            "Device baseline change refused, version outdated: organizationId={}, sentVersion={}, storedVersion={}";
}
