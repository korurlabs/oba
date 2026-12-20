package com.korur.oba.connect.apple.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.List;

/**
 * Constants of the ACME server of an Apple connection (RFC 8555 with device-attest-01).
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleAcmeConstant {

    private AppleAcmeConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    // Every ACME URL is the public device origin, this prefix, the connection id and one resource below.
    public static final String PATH_PREFIX = "/ulak/acme/";
    public static final String RESOURCE_DIRECTORY = "directory";
    public static final String RESOURCE_NEW_NONCE = "new-nonce";
    public static final String RESOURCE_NEW_ACCOUNT = "new-account";
    public static final String RESOURCE_NEW_ORDER = "new-order";
    public static final String RESOURCE_ACCOUNT = "account";
    public static final String RESOURCE_ORDER = "order";
    public static final String RESOURCE_AUTHORIZATION = "authz";
    public static final String RESOURCE_CHALLENGE = "chall";
    public static final String RESOURCE_FINALIZE = "finalize";
    public static final String RESOURCE_CERTIFICATE = "cert";

    // ── Headers ─────────────────────────────────────────────────────────────
    public static final String HEADER_REPLAY_NONCE = "Replay-Nonce";
    public static final String HEADER_LINK = "Link";
    // Every ACME response points back at the directory, as RFC 8555 section 7.1 asks.
    public static final String LINK_INDEX_FORMAT = "<%s>;rel=\"index\"";

    // ── Signatures ──────────────────────────────────────────────────────────
    // The JWS algorithms a Mac's Secure Enclave key signs with, and the only ones accepted; a refused
    // algorithm names them in its badSignatureAlgorithm problem.
    public static final List<String> SIGNATURE_ALGORITHMS = List.of("ES256", "ES384");

    // ── Statuses ────────────────────────────────────────────────────────────
    public static final String STATUS_VALID = "valid";

    // ── Nonces ──────────────────────────────────────────────────────────────
    // A Mac uses a nonce in its next request, seconds later; a short life keeps the table small and a
    // captured nonce useless soon after.
    public static final Duration NONCE_LIFETIME = Duration.ofMinutes(10);
    // 128 random bits, base64url without padding.
    public static final int NONCE_BYTES = 16;
}
