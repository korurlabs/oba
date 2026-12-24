package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages for verifying a Mac's device attestation. They name the order and the step that refused,
 * never the attestation, a certificate or a device identifier.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeAttestationHelperLogConstant {

    private AppleAcmeAttestationHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String ATTESTATION_READING = "Reading the device attestation of ACME order {}";
    public static final String ATTESTATION_READ = "Verified the device attestation of ACME order {}: {}";
    public static final String OBJECT_UNREADABLE =
            "Refused the device attestation of ACME order {}: not an Apple attestation object";
    public static final String CHAIN_UNREADABLE =
            "Refused the device attestation of ACME order {}: the certificate chain does not read";
    public static final String CHAIN_UNTRUSTED =
            "Refused the device attestation of ACME order {}: the chain does not lead to Apple's attestation root";
    public static final String EXTENSION_MISSING =
            "Refused the device attestation of ACME order {}: the leaf lacks extension {}";
}
