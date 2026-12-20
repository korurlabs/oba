package com.korur.oba.connect.apple.constant.validator;

/**
 * Log messages of the checks on the platform Apple configuration. Each names the environment key, never
 * its value.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConfigValidatorLogConstant {

    private AppleConfigValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MDM_VENDOR_PAIR_INCOMPLETE = "{} is set but {} is empty";
    public static final String ACME_BASE_URL_NOT_ORIGIN = "{} is not an https origin without a path";
    public static final String ATTESTATION_ROOT_FOREIGN = "{} is not Apple's Enterprise Attestation Root CA";
}
