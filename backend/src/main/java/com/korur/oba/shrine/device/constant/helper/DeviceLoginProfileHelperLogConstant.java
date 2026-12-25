package com.korur.oba.shrine.device.constant.helper;

/**
 * Purpose:
 * Log messages of building the login profile of a Mac.
 *
 * Bigger picture:
 * The profile carries the registration token that lets one Mac register at the login server, so these lines
 * name the Mac, the issuer and the steps, never the token or the profile content.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileHelperLogConstant {

    private DeviceLoginProfileHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String BUILDING_LOGIN_PROFILE = "Building the login profile: deviceId={}, issuer={}";
    public static final String LOGIN_PROFILE_BUILT = "Built the login profile: deviceId={}, payloads={}";
    public static final String STEP_STARTING = "Starting a login profile step: step={}";
    public static final String STEP_FINISHED = "Finished a login profile step: step={}";
}
