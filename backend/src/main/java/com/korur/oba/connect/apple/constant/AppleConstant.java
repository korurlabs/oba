package com.korur.oba.connect.apple.constant;

// 3. Java SDK
import java.util.regex.Pattern;

/**
 * PEM markers and algorithm names of the Apple credentials Ulak reads.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConstant {

    private AppleConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── PEM ─────────────────────────────────────────────────────────────────
    // A value holding this anywhere is a raw PEM, also when openssl pkcs12 wrote Bag Attributes before
    // it; anything else is read as the base64 of one.
    public static final String PEM_BEGIN_MARKER = "-----BEGIN ";
    // Line breaks and spaces a stored or pasted base64 value may carry; the strict decoder refuses them.
    public static final Pattern WHITESPACE = Pattern.compile("\\s");
    public static final String KEY_ALGORITHM_RSA = "RSA";
    public static final String KEY_ALGORITHM_EC = "EC";
    // Bouncy Castle names its elliptic curve keys ECDSA.
    public static final String KEY_ALGORITHM_ECDSA = "ECDSA";
    public static final String SIGNATURE_ALGORITHM_RSA = "SHA256withRSA";
    public static final String SIGNATURE_ALGORITHM_EC = "SHA256withECDSA";
    // Signed with the private key and checked with the certificate to prove the two belong together.
    public static final String KEY_MATCH_PROBE = "ulak-key-match-probe";
}
