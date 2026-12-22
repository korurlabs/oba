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
    public static final String RECOVERY_KEY_CHECKING = "Checking that an escrowed FileVault recovery key opens";
    public static final String RECOVERY_KEY_CHECKED = "Checked an escrowed FileVault recovery key: connectionId={}, "
            + "opens={}";
    public static final String ESCROW_CERTIFICATE_READING = "Reading the FileVault escrow certificate";
    public static final String ESCROW_CERTIFICATE_READ =
            "Read the FileVault escrow certificate of Apple connection: connectionId={}";
    public static final String ABM_SYNC_CONNECTIONS_LISTING = "Listing Apple connections to sync with Apple Business";
    public static final String ABM_SYNC_CONNECTIONS_LISTED =
            "Listed Apple connections to sync with Apple Business: count={}";
    public static final String ABM_SYNC_STATE_READING = "Reading the Apple Business sync state: connectionId={}";
    public static final String ABM_SYNC_STATE_READ =
            "Read the Apple Business sync state: connectionId={}, devicesFetched={}";
    public static final String ABM_SERVER_TOKEN_UNREADABLE =
            "The stored Apple Business server token could not be read: connectionId={}, cause={}";
    public static final String ABM_PROFILE_BUILDING =
            "Building the Apple Business enrollment profile: connectionId={}, devices={}";
    public static final String ABM_PROFILE_BUILT = "Built the Apple Business enrollment profile: connectionId={}";
    public static final String MDM_CONNECTION_FINDING = "Finding the Apple connection of a device path: connectionId={}";
    public static final String MDM_CONNECTION_FOUND =
            "Found the Apple connection of a device path: connectionId={}, found={}";
    public static final String PROFILE_SIGNING = "Signing a configuration profile for the organization's connection";
    public static final String PROFILE_SIGNED = "Signed a configuration profile with Apple connection: connectionId={}";
}
