package com.korur.oba.connect.apple.constant.validator;

/**
 * Log messages of the Apple credential validator. Each names the credential by the caller's label and
 * the error code, never its value.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialValidatorLogConstant {

    private AppleCredentialValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String UPLOADED_CREDENTIAL_REFUSED = "Refused the uploaded {}: {}";
    public static final String STORED_CREDENTIAL_UNREADABLE = "The stored {} could not be used: {}";
    public static final String UPLOADED_KEY_MISMATCH = "Refused the uploaded {}: it does not belong to the {}";
    public static final String STORED_KEY_MISMATCH = "The stored {} does not belong to the stored {}";
    public static final String CONFIGURED_CREDENTIAL_UNUSABLE = "The configured {} could not be used: {}";
    public static final String CONFIGURED_KEY_MISMATCH = "The configured {} does not belong to the configured {}";
}
