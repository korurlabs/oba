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

    // ── Platform configuration ──────────────────────────────────────────────
    public static final String PROPERTIES_PREFIX = "oba.integrations.apple";
    // The environment keys, which name a value in every startup failure; the value itself is never shown.
    public static final String ENV_MDM_VENDOR_CERTIFICATE = "ULAK_MDM_VENDOR_CERTIFICATE";
    public static final String ENV_MDM_VENDOR_KEY = "ULAK_MDM_VENDOR_KEY";
    public static final String ENV_ACME_BASE_URL = "ULAK_ACME_BASE_URL";
    public static final String ACME_BASE_URL_SCHEME = "https";
    public static final String CONFIGURED_CREDENTIAL_UNUSABLE = "%s is set but cannot be used (%s): give an "
            + "unencrypted PEM, raw or base64, of an X.509 certificate or of an RSA or EC private key";
    public static final String CONFIGURED_KEY_MISMATCH = "%s does not belong to %s: set the key of that certificate";
    public static final String MDM_VENDOR_PAIR_INCOMPLETE = "%s is set but %s is empty: set both or neither";
    public static final String ACME_BASE_URL_NOT_ORIGIN = "%s must be an https origin such as "
            + "https://api.example.com, without a path, a trailing slash, a query, a fragment or user info";
    public static final String ATTESTATION_ROOT_FOREIGN = "The bundled device attestation root is not Apple's "
            + "Enterprise Attestation Root CA: restore the file from Apple's certificate authority page";
    public static final String ATTESTATION_ROOT_UNREADABLE = "The bundled device attestation root cannot be read";
}
