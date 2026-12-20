package com.korur.oba.connect.apple.enums;

// 1. Framework-level
import org.springframework.http.HttpStatus;

/**
 * Purpose:
 * The ACME error types (RFC 8555 section 6.7) a Mac's request can be refused with, and their status.
 *
 * Bigger picture:
 * Apple's ACME client reads the problem type, not the status alone: badNonce makes it retry with the
 * fresh Replay-Nonce of the answer, every other type ends the order. ENROLLMENT_CLOSED keeps 401,
 * because a connection that cannot enroll Macs must answer like an unauthenticated request.
 * badAttestationStatement comes from the ACME device attestation draft, which registers it for a
 * device-attest-01 answer that does not verify.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum AppleAcmeProblemType {

    MALFORMED("malformed", HttpStatus.BAD_REQUEST, "The request is not a JWS this server accepts."),
    BODY_TOO_LARGE("malformed", HttpStatus.PAYLOAD_TOO_LARGE, "The request body is larger than the limit."),
    NOT_FOUND("malformed", HttpStatus.NOT_FOUND, "No such resource of this account."),
    BAD_NONCE("badNonce", HttpStatus.BAD_REQUEST,
            "The nonce is spent, unknown or expired; retry with the Replay-Nonce of this answer."),
    ACCOUNT_DOES_NOT_EXIST("accountDoesNotExist", HttpStatus.BAD_REQUEST, "No account of this server has this key."),
    UNAUTHORIZED("unauthorized", HttpStatus.FORBIDDEN, "The signature does not verify."),
    ENROLLMENT_CLOSED("unauthorized", HttpStatus.UNAUTHORIZED, "This server does not enroll Macs now."),
    REJECTED_IDENTIFIER("rejectedIdentifier", HttpStatus.BAD_REQUEST, "The identifier is refused."),
    BAD_ATTESTATION_STATEMENT("badAttestationStatement", HttpStatus.BAD_REQUEST,
            "The attestation does not verify."),
    BAD_CSR("badCSR", HttpStatus.BAD_REQUEST, "The certificate request is refused."),
    ORDER_NOT_READY("orderNotReady", HttpStatus.FORBIDDEN, "The order is not ready to finalize."),
    SERVER_INTERNAL("serverInternal", HttpStatus.INTERNAL_SERVER_ERROR, "The request failed on the server.");

    private static final String TYPE_PREFIX = "urn:ietf:params:acme:error:";

    private final String type;
    private final HttpStatus status;
    private final String detail;

    AppleAcmeProblemType(String name, HttpStatus status, String detail) {
        this.type = TYPE_PREFIX + name;
        this.status = status;
        this.detail = detail;
    }

    public String getType() {
        return type;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getDetail() {
        return detail;
    }
}
