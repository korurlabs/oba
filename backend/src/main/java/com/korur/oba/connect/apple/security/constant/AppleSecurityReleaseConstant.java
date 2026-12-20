package com.korur.oba.connect.apple.security.constant;

/**
 * Constants of the import of Apple's macOS security releases.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleSecurityReleaseConstant {

    private AppleSecurityReleaseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Import ──────────────────────────────────────────────────────────────
    public static final String IMPORT_LOCK_KEY = "apple-security-release-import";
}
