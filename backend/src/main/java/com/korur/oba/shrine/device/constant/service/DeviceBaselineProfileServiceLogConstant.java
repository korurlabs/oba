package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of storing the baseline profiles.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceBaselineProfileServiceLogConstant {

    private DeviceBaselineProfileServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String BASELINE_PROFILES_SAVING = "Saving the baseline profiles";
    public static final String BASELINE_PROFILES_SAVED = "Saved the baseline profiles: firewallVersion={}, "
            + "passcodeVersion={}, fileVaultEscrowVersion={}, fileVaultVersion={}";
}
