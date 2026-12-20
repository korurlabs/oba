package com.korur.oba.connect.apple.security.constant.service;

/**
 * Log messages of the Apple security release services.
 */
public final class AppleSecurityReleaseServiceLogConstant {

    private AppleSecurityReleaseServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String STORING_RELEASES = "Storing {} macOS security releases with {} current builds";
    public static final String RELEASES_STORED = "Stored macOS security releases: new={}";
    public static final String STORING_CVES = "Storing {} CVEs of release {}";
    public static final String RELEASE_NOT_FOUND = "Release {} no longer exists; its CVEs are not stored";
    public static final String CVES_STORED = "Stored {} new CVEs of release {}";
}
