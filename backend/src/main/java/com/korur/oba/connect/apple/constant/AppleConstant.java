package com.korur.oba.connect.apple.constant;

/**
 * Configuration prefix, PEM markers and startup refusals of the Apple integration.
 * Every refusal names environment keys only, never a value, because the values are keys and certificates.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConstant {

    private AppleConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.apple";

    // ── Environment keys ────────────────────────────────────────────────────
    public static final String ENV_ACME_BASE_URL = "ULAK_ACME_BASE_URL";
    public static final String ENV_APNS_CERTIFICATE = "ULAK_APNS_CERTIFICATE";
    public static final String ENV_APNS_PRIVATE_KEY = "ULAK_APNS_PRIVATE_KEY";
    public static final String ENV_APNS_TOPIC = "ULAK_APNS_TOPIC";
    public static final String ENV_ABM_SERVER_TOKEN = "ULAK_ABM_SERVER_TOKEN";
    public static final String ENV_ABM_TOKEN_KEY = "ULAK_ABM_TOKEN_KEY";
    public static final String ENV_PROFILE_SIGNING_CERTIFICATE = "ULAK_PROFILE_SIGNING_CERTIFICATE";
    public static final String ENV_PROFILE_SIGNING_KEY = "ULAK_PROFILE_SIGNING_KEY";
    public static final String ENV_DEVICE_CA_CERTIFICATE = "ULAK_DEVICE_CA_CERTIFICATE";
    public static final String ENV_DEVICE_CA_KEY = "ULAK_DEVICE_CA_KEY";
    public static final String ENV_FILEVAULT_ESCROW_CERTIFICATE = "ULAK_FILEVAULT_ESCROW_CERTIFICATE";
    public static final String ENV_FILEVAULT_ESCROW_KEY = "ULAK_FILEVAULT_ESCROW_KEY";

    // ── PEM ─────────────────────────────────────────────────────────────────
    // A value starting with this is a raw PEM; anything else is read as the base64 of one.
    public static final String PEM_BEGIN_MARKER = "-----BEGIN ";
    public static final String KEY_ALGORITHM_RSA = "RSA";
    public static final String KEY_ALGORITHM_EC = "EC";
    // Bouncy Castle names its elliptic curve keys ECDSA.
    public static final String KEY_ALGORITHM_ECDSA = "ECDSA";
    public static final String SIGNATURE_ALGORITHM_RSA = "SHA256withRSA";
    public static final String SIGNATURE_ALGORITHM_EC = "SHA256withECDSA";
    // Signed with the private key and checked with the certificate to prove the two belong together.
    public static final String KEY_MATCH_PROBE = "ulak-key-match-probe";

    // ── ACME ────────────────────────────────────────────────────────────────
    public static final String HTTPS_SCHEME = "https";
    public static final String PATH_SEPARATOR = "/";

    // ── Startup refusals ────────────────────────────────────────────────────
    public static final String VALUE_MISSING_MESSAGE = "%s is not set although %s is: set both or neither";
    public static final String CERTIFICATE_UNREADABLE_MESSAGE =
            "%s is not a readable X.509 certificate PEM, raw or base64";
    public static final String PRIVATE_KEY_UNREADABLE_MESSAGE =
            "%s is not a readable unencrypted private key PEM (PKCS#8, PKCS#1 or SEC1), raw or base64";
    public static final String KEY_ALGORITHM_UNSUPPORTED_MESSAGE = "%s is neither an RSA nor an EC key";
    public static final String KEY_MISMATCH_MESSAGE = "%s is not the private key of the certificate in %s";
    public static final String BASE64_UNREADABLE_MESSAGE = "%s is not valid base64";
    public static final String ACME_BASE_URL_INVALID_MESSAGE =
            "%s must be an https URL with a host and no trailing slash, query or fragment";
}
