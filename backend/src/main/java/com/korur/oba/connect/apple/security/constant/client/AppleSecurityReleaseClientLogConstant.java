package com.korur.oba.connect.apple.security.constant.client;

/**
 * Log messages of {@link com.korur.oba.connect.apple.security.client.AppleSecurityReleaseClient}.
 */
public final class AppleSecurityReleaseClientLogConstant {

    private AppleSecurityReleaseClientLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String FETCHING_RELEASES = "Fetching the macOS security releases from {}";
    public static final String RELEASES_FETCHED = "Fetched {} macOS security releases";
    public static final String FETCHING_BUILDS = "Fetching the current macOS builds from {}";
    public static final String BUILDS_FETCHED = "Fetched {} current macOS builds";
    public static final String FETCHING_CVES = "Fetching the CVEs of release {} from {}";
    public static final String CVES_FETCHED = "Fetched {} CVEs of release {}";
    public static final String FETCH_FAILED_STATUS = "Fetching {} failed with status {}";
    public static final String FETCH_FAILED_IO = "Fetching {} failed without an answer";
    public static final String ANSWER_TOO_LARGE = "Answer of {} is larger than {} bytes";
    public static final String FEED_UNREADABLE = "Apple's update feed {} is not the JSON Apple publishes";
}
