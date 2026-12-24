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
    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_VALID = "valid";
    public static final String STATUS_INVALID = "invalid";

    // ── Accounts ────────────────────────────────────────────────────────────
    // One account per key and connection; a concurrent new-account with the same key hits it.
    public static final String ACCOUNT_KEY_UNIQUE_CONSTRAINT = "apple_acme_accounts_connection_id_jwk_thumbprint_uk";

    // ── Orders ──────────────────────────────────────────────────────────────
    // Apple's ACME client sends the profile's ClientIdentifier as the value of this identifier type.
    public static final String IDENTIFIER_PERMANENT = "permanent-identifier";
    public static final String CHALLENGE_DEVICE_ATTEST = "device-attest-01";
    // A Mac completes its order within seconds of placing it; an hour covers a slow network and retries.
    public static final Duration ORDER_LIFETIME = Duration.ofHours(1);
    // 256 random bits, base64url without padding: 43 characters, within the token column.
    public static final int CHALLENGE_TOKEN_BYTES = 32;

    // ── device-attest-01 ────────────────────────────────────────────────────
    // Apple's attestation object names this format and carries the chain as attStmt.x5c, leaf first.
    public static final String ATTESTATION_FORMAT_APPLE = "apple";
    public static final String ATTESTATION_FIELD_FORMAT = "fmt";
    public static final String ATTESTATION_FIELD_STATEMENT = "attStmt";
    public static final String ATTESTATION_FIELD_CHAIN = "x5c";
    // A leaf and Apple's intermediate; a longer chain is no Apple attestation and is not parsed further.
    public static final int ATTESTATION_MAX_CHAIN_LENGTH = 4;
    // Leaf extensions of Apple's device attestation; their values are the raw bytes, not DER.
    public static final String OID_ATTESTED_SERIAL_NUMBER = "1.2.840.113635.100.8.9.1";
    public static final String OID_ATTESTED_UDID = "1.2.840.113635.100.8.9.2";
    public static final String OID_ATTESTATION_FRESHNESS = "1.2.840.113635.100.8.11.1";
    // The only trust anchor of an attestation, bundled as DER and checked by its SHA-256 fingerprint at
    // start, so a swapped file stops the api instead of trusting another root.
    public static final String ATTESTATION_ROOT_RESOURCE = "apple/ca/Apple_Enterprise_Attestation_Root_CA.der";
    public static final String ATTESTATION_ROOT_SHA256 =
            "ccf59ef8fcb3017d97f8b5fa6fa90e7a3f9283f76b55ac6cf6eda8b8b949f05b";

    // ── Issuance ────────────────────────────────────────────────────────────
    // A Mac identity lives a year; renewal replaces it before then, and never past the device CA.
    public static final Duration CERTIFICATE_VALIDITY = Duration.ofDays(365);
    // id-on-permanentIdentifier (RFC 4043), the SAN form the ACME device attestation draft names.
    public static final String OID_PERMANENT_IDENTIFIER = "1.3.6.1.5.5.7.8.3";
    public static final String CONTENT_TYPE_PEM_CHAIN = "application/pem-certificate-chain";
    public static final String DEVICE_CA_CERTIFICATE_LABEL = "device CA certificate";
    public static final String DEVICE_CA_KEY_LABEL = "device CA private key";

    // ── Nonces ──────────────────────────────────────────────────────────────
    // A Mac uses a nonce in its next request, seconds later; a short life keeps the table small and a
    // captured nonce useless soon after.
    public static final Duration NONCE_LIFETIME = Duration.ofMinutes(10);
    // 128 random bits, base64url without padding.
    public static final int NONCE_BYTES = 16;
}
