package com.korur.oba.shrine.device.constant.validator;

/**
 * Purpose:
 * Log messages of the Mac login profile rules.
 *
 * Bigger picture:
 * They name the Mac by its id only, never by its serial number or a registration token.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileValidatorLogConstant {

    private DeviceLoginProfileValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MAC_NOT_CLAIMED =
            "Login profile refused, the Mac has no claim within the request interval: deviceId={}";
    public static final String STEP_STARTING = "Starting a login profile check: step={}, deviceId={}";
    public static final String STEP_FINISHED = "Finished a login profile check: step={}, deviceId={}";
}
