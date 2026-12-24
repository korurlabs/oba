package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the Mac login settings service and its validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class DeviceLoginSettingsServiceLogConstant {

    private DeviceLoginSettingsServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SETTINGS_SAVING = "Saving the device login settings: issuer={}, teamId={}";
    public static final String SETTINGS_SAVED = "Saved the device login settings: settingsId={}, issuer={}, teamId={}";
    public static final String SETTINGS_REMOVING = "Removing the device login settings";
    public static final String SETTINGS_REMOVED = "Removed the device login settings: settingsId={}, issuer={}";
    public static final String SETTINGS_NOT_FOUND = "The organization has no device login settings";
    public static final String ISSUER_NOT_SERVED =
            "Device login settings refused, this server may not register the organization's Macs at issuer={}";
    public static final String VERSION_OUTDATED =
            "Device login settings refused, version outdated: organizationId={}, sentVersion={}, storedVersion={}";
    public static final String STEP_STARTING = "Starting a device login settings step: step={}";
    public static final String STEP_FINISHED = "Finished a device login settings step: step={}";
}
