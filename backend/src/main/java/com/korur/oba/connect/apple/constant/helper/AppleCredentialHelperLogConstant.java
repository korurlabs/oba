package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages of the Apple credential helper. Each names the credential by the caller's label, never
 * its value, because the values are keys and certificates.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialHelperLogConstant {

    private AppleCredentialHelperLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String READING_CERTIFICATE = "Reading the {} from a {} value";
    public static final String CERTIFICATE_READ = "Read the {}: certificate expiring at {}";
    public static final String READING_PRIVATE_KEY = "Reading the {} from a {} value";
    public static final String PRIVATE_KEY_READ = "Read the {}: {} key";
    public static final String CHECKING_KEY_MATCH = "Checking that the {} belongs to the {}";
    public static final String KEY_MATCH_CHECKED = "The {} belongs to the {}";
    public static final String WRITING_CERTIFICATE_DER = "Writing the {} as DER";
    public static final String CERTIFICATE_DER_WRITTEN = "Wrote the {} as DER: bytes={}";
    public static final String ENCODING_CERTIFICATE_DER = "Encoding a certificate as DER";
    public static final String CERTIFICATE_DER_ENCODED = "Encoded a certificate as DER: encoded={}";
}
