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
    public static final String CHECKING_CVES = "Checking the CVEs of security notes {}: cves={}";
    public static final String CVES_CHECKED = "Checked the CVEs of security notes {}";
    public static final String TOO_MANY_CVES = "Security notes {} name more than {} CVEs";
    public static final String CHECKING_ADVISORY_URL = "Checking the security notes address of release {}";
    public static final String ADVISORY_URL_CHECKED = "Checked the security notes address of release {}";
    public static final String ADVISORY_URL_FOREIGN = "Security notes address of release {} is not on Apple's support site";
}
