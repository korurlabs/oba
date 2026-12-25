package com.korur.oba.shrine.device.constant.helper;

/**
 * Purpose:
 * Log messages of building the baseline profiles and the WARP profile. They carry the baseline values, never
 * the profile content or the Cloudflare team.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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
    public static final String BUILDING_FILEVAULT_PROFILE = "Building the FileVault profile: fileVaultRequired={}";
    public static final String FILEVAULT_PROFILE_BUILT = "Built the FileVault profile: payloads={}";
    public static final String BUILDING_FILEVAULT_ESCROW_PROFILE = "Building the FileVault escrow profile";
    public static final String FILEVAULT_ESCROW_PROFILE_BUILT = "Built the FileVault escrow profile: payloads={}";
    public static final String BUILDING_WARP_PROFILE = "Building the Cloudflare WARP profile";
    public static final String WARP_PROFILE_BUILT = "Built the Cloudflare WARP profile";
    public static final String STEP_STARTING = "Starting a baseline profile step: step={}";
    public static final String STEP_FINISHED = "Finished a baseline profile step: step={}";
}
