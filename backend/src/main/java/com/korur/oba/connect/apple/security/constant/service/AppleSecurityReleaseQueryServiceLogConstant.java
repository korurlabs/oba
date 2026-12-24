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

    public static final String FIXED_CVES_LISTING =
            "Listing the CVEs fixed by macOS security releases: majorVersions={}";
    public static final String FIXED_CVES_LISTED =
            "Listed the CVEs fixed by macOS security releases: majorVersions={}, releases={}, cves={}";
    public static final String FIXED_CVES_MAPPING = "Mapping the CVEs fixed by macOS security releases: releases={}";
    public static final String FIXED_CVES_MAPPED = "Mapped the CVEs fixed by macOS security releases: entries={}";
    public static final String STEP_STARTING = "Starting a macOS security release mapping step: step={}";
    public static final String STEP_FINISHED = "Finished a macOS security release mapping step: step={}";
}
