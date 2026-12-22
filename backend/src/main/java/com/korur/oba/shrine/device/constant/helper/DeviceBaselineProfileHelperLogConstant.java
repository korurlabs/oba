package com.korur.oba.shrine.device.constant.helper;

/**
 * Purpose:
 * Log messages of building the baseline profiles. They carry the baseline values, never the profile content.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceBaselineProfileHelperLogConstant {

    private DeviceBaselineProfileHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String BUILDING_FIREWALL_PROFILE = "Building the firewall profile: firewallEnabled={}";
    public static final String FIREWALL_PROFILE_BUILT = "Built the firewall profile: payloads={}";
    public static final String BUILDING_PASSCODE_PROFILE = "Building the passcode profile: screenLockSeconds={}, "
            + "minimumPasswordLength={}";
    public static final String PASSCODE_PROFILE_BUILT = "Built the passcode profile: screenLockMinutes={}";
    public static final String STEP_STARTING = "Starting a baseline profile step: step={}";
    public static final String STEP_FINISHED = "Finished a baseline profile step: step={}";
}
