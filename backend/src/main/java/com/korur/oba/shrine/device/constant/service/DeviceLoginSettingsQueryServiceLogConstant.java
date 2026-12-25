package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the Mac login settings reads. They name the settings row, never the organization, which is on
 * every line of the request already.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class DeviceLoginSettingsQueryServiceLogConstant {

    private DeviceLoginSettingsQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SETTINGS_READING = "Reading the device login settings";
    public static final String SETTINGS_READ = "Read the device login settings: settingsId={}, version={}";
}
