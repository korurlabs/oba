package com.korur.oba.connect.apple.constant.controller;

/**
 * Log message constants for the Apple connection controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionControllerLogConstant {

    private AppleConnectionControllerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_LIST_REQUEST = "Received request to list Apple connections";
    public static final String CONNECTION_LIST_COMPLETED = "List Apple connections request completed";

    public static final String CONNECTION_GET_REQUEST = "Received request to get Apple connection {}";
    public static final String CONNECTION_GET_COMPLETED = "Get Apple connection {} request completed";

    public static final String CONNECTION_CREATE_REQUEST = "Received request to create Apple connection";
    public static final String CONNECTION_CREATE_COMPLETED = "Create Apple connection request completed: {}";

    public static final String CONNECTION_DELETE_REQUEST = "Received request to delete Apple connection {}";
    public static final String CONNECTION_DELETE_COMPLETED = "Delete Apple connection {} request completed";

    public static final String ABM_CERTIFICATE_REQUEST =
            "Received request to download the Apple Business certificate of Apple connection {}";
    public static final String ABM_CERTIFICATE_COMPLETED =
            "Download of the Apple Business certificate of Apple connection {} completed";

    public static final String APNS_REQUEST_REQUEST =
            "Received request to create an APNs request for Apple connection {}";
    public static final String APNS_REQUEST_COMPLETED = "Create APNs request for Apple connection {} completed";

    public static final String APNS_CERTIFICATE_REQUEST =
            "Received request to upload the APNs certificate of Apple connection {}";
    public static final String APNS_CERTIFICATE_COMPLETED =
            "Upload of the APNs certificate of Apple connection {} completed";

    public static final String ABM_TOKEN_REQUEST =
            "Received request to upload the ABM server token of Apple connection {}";
    public static final String ABM_TOKEN_COMPLETED = "Upload of the ABM server token of Apple connection {} completed";
}
