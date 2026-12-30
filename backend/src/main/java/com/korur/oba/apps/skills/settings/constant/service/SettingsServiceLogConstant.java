package com.korur.oba.apps.skills.settings.constant.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages of the settings services.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SettingsServiceLogConstant {

    private SettingsServiceLogConstant() {
    }

    // --- Reads ---
    public static final String LOADING_VERSION_SETTINGS = "Loading the settings of version {}";

    // --- Writes ---
    public static final String SETTINGS_REPLACED = "Replaced the settings of version {} in organization {}: {} removed, {} written";
}
