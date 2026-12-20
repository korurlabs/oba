package com.korur.oba.shrine.device.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Purpose:
 * Lifetimes and derivation labels of the ClientIdentifiers a Mac presents to the ACME server.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class DeviceEnrollmentRequestConstant {

    private DeviceEnrollmentRequestConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // A Mac in Setup Assistant runs ACME within minutes of its enroll; a day covers a Mac that loses its
    // network midway, and a replayed enroll after that gets a new value instead of a stale one.
    public static final Duration ENROLL_REQUEST_LIFETIME = Duration.ofHours(24);

    // The derivation key is a MAC of this label under the platform secret, so the key used for
    // ClientIdentifiers is never the key that encrypts stored secrets.
    public static final String CLIENT_IDENTIFIER_KEY_LABEL = "ulak-device-client-identifier";
    public static final String HMAC_ALGORITHM = "HmacSHA256";
    // Separates the derivation inputs, none of which can contain it (UUID, serial, decimal digits).
    public static final String DERIVATION_SEPARATOR = "|";
}
