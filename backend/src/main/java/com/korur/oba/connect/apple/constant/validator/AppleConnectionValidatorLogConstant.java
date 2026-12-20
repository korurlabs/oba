package com.korur.oba.connect.apple.constant.validator;

/**
 * Log message constants for the refusals of the Apple connection validator.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionValidatorLogConstant {

    private AppleConnectionValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_NOT_FOUND = "Apple connection not found: connectionId={}";
    public static final String ORGANIZATION_CONNECTION_NOT_FOUND = "The organization has no Apple connection";
    public static final String CONNECTION_EXISTS =
            "Apple connection not created, the organization already has one: connectionId={}";
    public static final String CONNECTION_IN_USE =
            "Apple connection not deleted, Macs of the organization are still enrolled: connectionId={}";
    public static final String MDM_VENDOR_NOT_CONFIGURED =
            "APNs request refused, the MDM vendor certificate and key are not configured";
    public static final String APNS_REQUEST_MISSING =
            "APNs certificate refused, no APNs request is waiting: connectionId={}";
    public static final String CERTIFICATE_FILE_MISSING = "APNs certificate refused, the file part is missing or empty";
    public static final String CERTIFICATE_FILE_TOO_LARGE =
            "APNs certificate refused, the file is too large: sizeBytes={}, limitBytes={}";
    public static final String SERVER_TOKEN_FILE_MISSING = "ABM server token refused, the file part is missing or empty";
    public static final String SERVER_TOKEN_FILE_TOO_LARGE =
            "ABM server token refused, the file is too large: sizeBytes={}, limitBytes={}";
    public static final String APNS_TOPIC_MISSING =
            "APNs certificate refused, its subject names no com.apple.mgmt. topic";
    public static final String APNS_TOPIC_CHANGED =
            "APNs certificate refused, its topic differs from the stored one: connectionId={}, stored={}, uploaded={}";
}
