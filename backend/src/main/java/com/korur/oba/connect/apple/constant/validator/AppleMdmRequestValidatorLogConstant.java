package com.korur.oba.connect.apple.constant.validator;

/**
 * Purpose:
 * Log messages of the resolution of a device path's Apple connection. They name the path, never a body.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class AppleMdmRequestValidatorLogConstant {

    private AppleMdmRequestValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CONNECTION_RESOLVING = "Resolving the Apple connection of device path {}";
    public static final String CONNECTION_RESOLVED = "Resolved the Apple connection of device path {}: found={}";
}
