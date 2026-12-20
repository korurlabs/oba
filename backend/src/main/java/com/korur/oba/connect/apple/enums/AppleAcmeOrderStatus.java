package com.korur.oba.connect.apple.enums;

/**
 * Purpose:
 * State of a certificate order on an Apple connection's ACME server, as RFC 8555 names it.
 *
 * Bigger picture:
 * An order has one authorization with one device-attest-01 challenge, so the order status also stands
 * for theirs: PENDING until the attestation passes, READY until the Mac finalizes, VALID once the
 * certificate is issued, INVALID after a failed attestation or issuance. Backed by the PostgreSQL enum
 * shrine_apple_acme_order_status_enum; a new constant needs a migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum AppleAcmeOrderStatus {

    // Created; the Mac has not yet answered the device-attest-01 challenge.
    PENDING,

    // The attestation passed; the order waits for the Mac's certificate request.
    READY,

    // The certificate is issued and its PENDING enrollment written.
    VALID,

    // The attestation or the certificate request was refused; the order never issues.
    INVALID
}
