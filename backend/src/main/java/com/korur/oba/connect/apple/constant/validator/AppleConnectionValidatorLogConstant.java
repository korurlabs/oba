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
    public static final String CONNECTION_EXISTS =
            "Apple connection not created, the organization already has one: connectionId={}";
    public static final String CONNECTION_IN_USE =
            "Apple connection not deleted, Macs of the organization are still enrolled: connectionId={}";
    public static final String MDM_VENDOR_NOT_CONFIGURED =
            "APNs request refused, the MDM vendor certificate and key are not configured";
}
