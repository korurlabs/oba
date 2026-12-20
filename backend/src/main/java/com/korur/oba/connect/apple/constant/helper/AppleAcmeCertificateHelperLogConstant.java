package com.korur.oba.connect.apple.constant.helper;

/**
 * Log message constants for reading certificate requests and issuing Mac identities. They name ids and
 * reasons, never a serial, a UDID or a key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeCertificateHelperLogConstant {

    private AppleAcmeCertificateHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CSR_READING = "Reading the certificate request of ACME order {}";
    public static final String CSR_UNREADABLE = "Certificate request of ACME order {} refused: unreadable ({})";
    public static final String CSR_SIGNATURE_INVALID = "Certificate request of ACME order {} refused: bad signature";
    public static final String CSR_READ = "Read the certificate request of ACME order {}";
    public static final String CERTIFICATE_ISSUING = "Issuing the Mac identity of ACME order {}";
    public static final String CERTIFICATE_SIGNING = "Signing the Mac identity of ACME order {}";
    public static final String CERTIFICATE_SIGNED = "Signed the Mac identity of ACME order {}";
    public static final String CERTIFICATE_ISSUED = "Issued the Mac identity of ACME order {}: notAfter={}";
    public static final String CERTIFICATE_ISSUANCE_FAILED = "Issuing the Mac identity of ACME order {} failed";
}
