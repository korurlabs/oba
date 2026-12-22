package com.korur.oba.connect.apple.security.constant.service;

/**
 * Log messages of the read side of Apple's macOS security releases.
 */
public final class AppleSecurityReleaseQueryServiceLogConstant {

    private AppleSecurityReleaseQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RELEASES_LISTING = "Listing macOS security releases of major versions {}";
    public static final String RELEASES_LISTED = "Listed macOS security releases: majorVersions={}, count={}";
}
