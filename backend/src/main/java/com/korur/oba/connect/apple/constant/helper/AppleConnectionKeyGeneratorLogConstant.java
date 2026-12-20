package com.korur.oba.connect.apple.constant.helper;

/**
 * Log messages of the Apple connection key generator. Each names a key pair by its role, never a key or a
 * certificate, because the values are credentials.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionKeyGeneratorLogConstant {

    private AppleConnectionKeyGeneratorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String GENERATING_KEYS = "Generating the key pairs of the Apple connection of organization {}";
    public static final String KEYS_GENERATED = "Generated the key pairs of the Apple connection of organization {}";
    public static final String GENERATING_KEY_PAIR = "Generating the {} key pair";
    public static final String KEY_PAIR_GENERATED = "Generated the {} key pair: certificate expiring at {}";
    public static final String KEY_PAIR_GENERATION_FAILED = "Generating the {} key pair failed";
    public static final String CHECKING_READ_BACK = "Reading the {} key pair back";
    public static final String READ_BACK_CHECKED = "The {} key pair reads back and matches";
}
