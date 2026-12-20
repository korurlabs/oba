package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the reads of Apple connections. They name ids and counts, never a key, a
 * certificate or a token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionQueryServiceLogConstant {

    private AppleConnectionQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTIONS_LISTING = "Listing Apple connections";
    public static final String CONNECTIONS_LISTED = "Listed Apple connections: count={}";
    public static final String CONNECTION_READING = "Reading Apple connection: connectionId={}";
    public static final String CONNECTION_READ = "Read Apple connection: connectionId={}, status={}";
    public static final String ABM_CERTIFICATE_READING =
            "Reading the Apple Business certificate of Apple connection: connectionId={}";
    public static final String ABM_CERTIFICATE_READ =
            "Read the Apple Business certificate of Apple connection: connectionId={}";
    public static final String DEVICE_CONNECTION_FINDING = "Finding the Apple connection of a device path: connectionId={}";
    public static final String DEVICE_CONNECTION_FOUND =
            "Found the Apple connection of a device path: connectionId={}, found={}";
    public static final String CONNECTION_IDS_LISTING = "Listing the IDs of every Apple connection";
    public static final String CONNECTION_IDS_LISTED = "Listed the IDs of every Apple connection: count={}";
    public static final String RECOVERY_KEY_OPENING = "Opening an escrowed FileVault recovery key";
    public static final String RECOVERY_KEY_OPENED =
            "Opened an escrowed FileVault recovery key with Apple connection: connectionId={}";
}
