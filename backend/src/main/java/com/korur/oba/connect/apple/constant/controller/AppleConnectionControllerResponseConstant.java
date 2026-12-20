package com.korur.oba.connect.apple.constant.controller;

/**
 * Response message constants for the Apple connection controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionControllerResponseConstant {

    private AppleConnectionControllerResponseConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String RESPONSE_CONNECTION_LIST_RETRIEVED = "Apple connections retrieved successfully";
    public static final String RESPONSE_CONNECTION_RETRIEVED = "Apple connection retrieved successfully";
    public static final String RESPONSE_CONNECTION_CREATED = "Apple connection created successfully";
    public static final String RESPONSE_CONNECTION_DELETED = "Apple connection deleted successfully";
    public static final String RESPONSE_APNS_CERTIFICATE_UPLOADED = "Push certificate uploaded successfully";
    public static final String RESPONSE_ABM_TOKEN_UPLOADED = "Apple Business server token uploaded successfully";
}
