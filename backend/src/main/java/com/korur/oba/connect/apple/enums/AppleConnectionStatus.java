package com.korur.oba.connect.apple.enums;

/**
 * Purpose:
 * State of an organization's Apple connection, as the uploads and the daily check left it.
 *
 * Bigger picture:
 * A connection can serve Macs only once it holds an unexpired Apple Business server token and push
 * certificate; the status tells an admin which of the three states the connection is in without reading
 * the credentials. Backed by the PostgreSQL enum shrine_apple_connection_status_enum; a new constant
 * needs a migration that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum AppleConnectionStatus {

    // Created with its generated keys; the server token or the push certificate is still missing.
    PENDING,

    // A server token and a push certificate are stored and unexpired.
    CONNECTED,

    // The daily check found an expired value or a refused Apple Business call; the error code is kept.
    FAILING
}
