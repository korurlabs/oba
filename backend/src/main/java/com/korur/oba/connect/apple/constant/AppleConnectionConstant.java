package com.korur.oba.connect.apple.constant;

/**
 * Request paths, download names, audit names and constraint names of an organization's Apple connection.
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
    public static final String APNS_REQUEST_PATH = CONNECTION_PATH + "/apns-request";
    public static final String APNS_CERTIFICATE_PATH = CONNECTION_PATH + "/apns-certificate";
    public static final String ABM_TOKEN_PATH = CONNECTION_PATH + "/abm-token";

    // ── Downloads ───────────────────────────────────────────────────────────
    // Apple Business asks for a public key file in PEM; the name tells the admin which upload it is for.
    public static final String ABM_CERTIFICATE_FILE_NAME = "ulak-apple-business-certificate.pem";
    public static final String PEM_MEDIA_TYPE = "application/x-pem-file";
    // Apple's push certificate portal takes the request as a text file holding base64.
    public static final String APNS_REQUEST_MEDIA_TYPE = "text/plain";

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ENTITY_TYPE = "AppleConnection";
    public static final String AUDIT_ACTION_CONNECTION_CREATED = "APPLE_CONNECTION_CREATED";
    public static final String AUDIT_ACTION_CONNECTION_DELETED = "APPLE_CONNECTION_DELETED";
    public static final String AUDIT_ACTION_APNS_REQUEST_CREATED = "APPLE_APNS_REQUEST_CREATED";
    public static final String AUDIT_ACTION_APNS_CERTIFICATE_UPLOADED = "APPLE_APNS_CERTIFICATE_UPLOADED";
    public static final String AUDIT_ACTION_ABM_TOKEN_UPLOADED = "APPLE_ABM_TOKEN_UPLOADED";
    // Audit values name the step's public facts: the status and the expiry of each certificate, never a key.
    public static final String AUDIT_FIELD_STATUS = "status";
    public static final String AUDIT_FIELD_DEVICE_CA_NOT_AFTER = "deviceCaNotAfter";
    public static final String AUDIT_FIELD_PROFILE_SIGNING_NOT_AFTER = "profileSigningNotAfter";
    public static final String AUDIT_FIELD_FILEVAULT_ESCROW_NOT_AFTER = "filevaultEscrowNotAfter";
    public static final String AUDIT_FIELD_ABM_CERTIFICATE_NOT_AFTER = "abmCertificateNotAfter";
    public static final String AUDIT_FIELD_ABM_TOKEN_NOT_AFTER = "abmTokenNotAfter";
    public static final String AUDIT_FIELD_APNS_CERTIFICATE_NOT_AFTER = "apnsCertificateNotAfter";
    public static final String AUDIT_FIELD_APNS_TOPIC = "apnsTopic";
    public static final String AUDIT_FIELD_APNS_RENEWAL_PENDING = "apnsRenewalPending";

    // ── Constraints ─────────────────────────────────────────────────────────
    // Backs the one-connection check against a concurrent create.
    public static final String ORGANIZATION_UNIQUE_CONSTRAINT = "apple_connections_organization_id_uk";
}
