package com.korur.oba.shrine.device.constant.helper;

/**
 * Purpose:
 * Log messages of the ClientIdentifier derivation. None of them carries the value or the secret.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceClientIdentifierHelperLogConstant {

    private DeviceClientIdentifierHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DERIVATION_UNAVAILABLE = "The ClientIdentifier derivation is unavailable: {}";
}
