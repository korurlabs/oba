package com.korur.oba.connect.apple.security.constant.validator;

/**
 * Log messages of {@link com.korur.oba.connect.apple.security.validator.AppleSecurityReleaseValidator}.
 */
public final class AppleSecurityReleaseValidatorLogConstant {

    private AppleSecurityReleaseValidatorLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String CHECKING_RELEASES = "Checking the macOS releases read from Apple's page: releases={}";
    public static final String RELEASES_CHECKED = "Checked the macOS releases read from Apple's page: releases={}";
    public static final String NO_RELEASES_LISTED = "Apple's security releases page lists no macOS release, its shape changed";
    public static final String TOO_MANY_RELEASES = "Apple's security releases page lists more than {} macOS releases";
}
