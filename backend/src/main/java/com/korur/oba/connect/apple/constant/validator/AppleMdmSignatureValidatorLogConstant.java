package com.korur.oba.connect.apple.constant.validator;

/**
 * Purpose:
 * Log messages of the device signature check. They name the connection, the reason of a refusal and
 * certificate fingerprints, never the body or the signature.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public final class AppleMdmSignatureValidatorLogConstant {

    private AppleMdmSignatureValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SIGNATURE_CHECKING = "Checking the device signature on Apple connection {}";
    public static final String SIGNATURE_CHECKED = "Checked the device signature on Apple connection {}: accepted={}";
    public static final String ENROLLMENT_REFUSED =
            "Refused the device signature on Apple connection {}: enrollment {} is {} or of another organization";
    public static final String FINGERPRINT_FAILED = "Computing the fingerprint of verified device certificate {} failed";
    public static final String SIGNATURE_REFUSED = "Refused the device signature on Apple connection {}: {}";
}
