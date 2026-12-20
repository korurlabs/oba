package com.korur.oba.connect.apple.abm.constant.helper;

/**
 * Log messages of the ABM server token decryptor. They never name a value of the token.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AbmServerTokenDecryptorLogConstant {

    private AbmServerTokenDecryptorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DECRYPTING_TOKEN = "Decrypting an ABM server token of {} bytes";
    public static final String TOKEN_DECRYPTED = "Decrypted the ABM server token: access expires at {}";
}
