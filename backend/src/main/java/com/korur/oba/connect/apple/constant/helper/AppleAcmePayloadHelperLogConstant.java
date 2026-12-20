package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages for reading the payload of a signed ACME request. They name the expected shape, never the
 * payload, which a Mac controls.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmePayloadHelperLogConstant {

    private AppleAcmePayloadHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PAYLOAD_MALFORMED = "An ACME payload did not read as {}";
}
