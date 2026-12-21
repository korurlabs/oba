package com.korur.oba.shrine.device.constant.service;

/**
 * Purpose:
 * Log messages of the ticket for a Mac identity certificate that ends soon. Serials are never part of them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceCertificateExpiryAlertServiceLogConstant {

    private DeviceCertificateExpiryAlertServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String EXPIRY_REPORTING = "Reporting the ending identity of enrollment {}";
    public static final String EXPIRY_REPORTED =
            "Reported the ending identity of enrollment {} in organization {}, ending at {}: {}";
}
