package com.korur.oba.apps.skills.settings.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The .claude/settings.json keys of the settings domain.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SettingsConstant {

    private SettingsConstant() {
    }

    // --- Keys of .claude/settings.json ---
    public static final String SETTINGS_PERMISSIONS = "permissions";
    public static final String SETTINGS_HOOKS = "hooks";
    public static final String SETTINGS_ALLOW = "allow";
    public static final String SETTINGS_ASK = "ask";
    public static final String SETTINGS_DENY = "deny";
    public static final String SETTINGS_MATCHER = "matcher";
    public static final String SETTINGS_TYPE = "type";
    public static final String SETTINGS_COMMAND = "command";
}
