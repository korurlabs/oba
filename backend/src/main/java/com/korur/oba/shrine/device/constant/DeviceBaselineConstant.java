package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Holds the defaults of the device baseline, which apply to an organization that has not set its own.
 *
 * Bigger picture:
 * The defaults are a safe fleet from the first Mac on: FileVault and firewall enforced, a five-minute screen lock,
 * twelve-character passwords, two weeks to install a security release and macOS 14 or later.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceBaselineConstant {

    private DeviceBaselineConstant() {
        // Private constructor to prevent instantiation
    }

    public static final boolean DEFAULT_FILEVAULT_REQUIRED = true;
    public static final boolean DEFAULT_FIREWALL_ENABLED = true;
    public static final int DEFAULT_SCREEN_LOCK_SECONDS = 300;
    public static final int DEFAULT_MINIMUM_PASSWORD_LENGTH = 12;
    public static final int DEFAULT_UPDATE_DEADLINE_DAYS = 14;
    public static final String DEFAULT_MINIMUM_MACOS_VERSION = "14.0";

    // ── Path ────────────────────────────────────────────────────────────────
    public static final String DEVICE_BASELINE_PATH = "/device-baseline";
}
