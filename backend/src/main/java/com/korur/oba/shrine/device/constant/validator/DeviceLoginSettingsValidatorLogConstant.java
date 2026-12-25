package com.korur.oba.shrine.device.constant.validator;

/**
 * Purpose:
 * Log messages of the Mac login settings rules.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class DeviceLoginSettingsValidatorLogConstant {

    private DeviceLoginSettingsValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SETTINGS_NOT_FOUND = "The organization has no device login settings";
    public static final String ISSUER_NOT_SERVED =
            "Device login settings refused, this server may not register the organization's Macs at issuer={}";
    public static final String VERSION_OUTDATED =
            "Device login settings refused, version outdated: sentVersion={}, storedVersion={}";
}
