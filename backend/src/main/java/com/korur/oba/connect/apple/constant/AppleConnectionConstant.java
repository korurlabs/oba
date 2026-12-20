package com.korur.oba.connect.apple.constant;

/**
 * Request paths, and download names of an organization's Apple connection.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionConstant {

    private AppleConnectionConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    // Under no app: the connection belongs to the organization, like its Azure connections.
    public static final String CONNECTIONS_PATH = "/apple/connections";
    public static final String CONNECTION_PATH = "/{connectionId}";
    public static final String ABM_CERTIFICATE_PATH = CONNECTION_PATH + "/abm-certificate";

    // ── Downloads ───────────────────────────────────────────────────────────
    // Apple Business asks for a public key file in PEM; the name tells the admin which upload it is for.
    public static final String ABM_CERTIFICATE_FILE_NAME = "ulak-apple-business-certificate.pem";
    public static final String PEM_MEDIA_TYPE = "application/x-pem-file";
}
