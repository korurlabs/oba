package com.korur.oba.connect.apple.constant;

/**
 * Names and sizes of the key pairs Ulak generates for an Apple connection.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionKeyConstant {

    private AppleConnectionKeyConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Names of a generated pair's certificate and key in log lines and refusals, from the pair's role.
    public static final String CERTIFICATE_LABEL_FORMAT = "%s certificate";
    public static final String PRIVATE_KEY_LABEL_FORMAT = "%s private key";
    // Bits of a certificate serial number: random, positive and within the 20 octets X.509 allows.
    public static final int SERIAL_NUMBER_BITS = 158;
}
