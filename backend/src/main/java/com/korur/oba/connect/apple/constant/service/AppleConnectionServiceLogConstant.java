package com.korur.oba.connect.apple.constant.service;

/**
 * Log message constants for the writes to Apple connections. They name ids and statuses, never a key,
 * a certificate or a token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionServiceLogConstant {

    private AppleConnectionServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_CREATING = "Creating Apple connection";
    public static final String CONNECTION_CREATED = "Apple connection created: connectionId={}";
    public static final String CONNECTION_DELETING = "Deleting Apple connection: connectionId={}";
    public static final String CONNECTION_DELETED = "Apple connection deleted: connectionId={}";
    public static final String CONNECTION_CREATE_RACE_LOST =
            "Apple connection not created, a concurrent request created the organization's connection first";
    public static final String APNS_REQUEST_CREATING = "Creating an APNs request: connectionId={}";
    public static final String APNS_REQUEST_CREATED = "APNs request created, its key waits for the certificate: connectionId={}";
    public static final String APNS_CERTIFICATE_UPLOADING = "Uploading an APNs certificate: connectionId={}";
    public static final String APNS_CERTIFICATE_UPLOADED =
            "APNs certificate stored: connectionId={}, notAfter={}, status={}";
    public static final String APNS_CERTIFICATE_FILE_UNREADABLE =
            "APNs certificate upload could not be read from the request: connectionId={}";
    public static final String ABM_TOKEN_UPLOADING = "Uploading an ABM server token: connectionId={}";
    public static final String ABM_TOKEN_PROVEN = "ABM server token accepted by Apple, storing it: connectionId={}";
    public static final String ABM_TOKEN_UPLOADED = "ABM server token stored: connectionId={}, notAfter={}, status={}";
    public static final String ABM_TOKEN_FILE_UNREADABLE =
            "ABM server token upload could not be read from the request: connectionId={}";
    public static final String CHECK_RESULT_RECORDING = "Recording the daily check of Apple connection: connectionId={}";
    public static final String CHECK_RESULT_RECORDED =
            "Recorded the daily check of Apple connection: connectionId={}, status={}, lastError={}";
    public static final String CHECK_RESULT_SKIPPED_CONNECTION_GONE =
            "Daily check result not recorded, the Apple connection no longer exists: connectionId={}";
    public static final String ABM_DEVICE_POSITION_RECORDING =
            "Recording the Apple Business device list position: connectionId={}, devicesFetched={}";
    public static final String ABM_FULL_READ_STARTING =
            "Starting a full read of the Apple Business device list: connectionId={}, startedAt={}";
    public static final String ABM_PROFILE_RECORDING =
            "Recording the Apple Business enrollment profile: connectionId={}, profileUuid={}";
    public static final String ABM_SYNC_OUTCOME_RECORDING =
            "Recording the Apple Business sync outcome: connectionId={}, errorCode={}";
}
