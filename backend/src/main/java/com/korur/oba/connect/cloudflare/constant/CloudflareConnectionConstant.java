package com.korur.oba.connect.cloudflare.constant;

/**
 * Request paths, value formats, audit names and constraint names of an organization's Cloudflare
 * connection.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareConnectionConstant {

    private CloudflareConnectionConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    // Under no app: the connection belongs to the organization, like its Apple connection.
    public static final String CONNECTIONS_PATH = "/cloudflare/connections";
    public static final String CONNECTION_PATH = "/{connectionId}";

    // ── Formats ─────────────────────────────────────────────────────────────
    // A hostname label under cloudflareaccess.com, the only domain Access issues team domains on. Lower case
    // only, so the stored value equals the issuer of the JWT byte for byte.
    public static final String TEAM_DOMAIN_PATTERN = "^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.cloudflareaccess\\.com$";
    public static final String TEAM_DOMAIN_PATTERN_MESSAGE =
            "Team domain must be a lower-case hostname ending in .cloudflareaccess.com";
    // Access shows the AUD tag as 64 lower-case hex characters and puts it in the JWT the same way.
    public static final String AUD_TAG_PATTERN = "^[0-9a-f]{64}$";
    public static final String AUD_TAG_PATTERN_MESSAGE = "AUD tag must be 64 lower-case hex characters";
    public static final String TEAM_DOMAIN_REQUIRED_MESSAGE = "Team domain is required";
    public static final String AUD_TAG_REQUIRED_MESSAGE = "AUD tag is required";

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ENTITY_TYPE = "CloudflareConnection";
    public static final String AUDIT_ACTION_CONNECTION_CREATED = "CLOUDFLARE_CONNECTION_CREATED";
    public static final String AUDIT_ACTION_CONNECTION_UPDATED = "CLOUDFLARE_CONNECTION_UPDATED";
    public static final String AUDIT_ACTION_CONNECTION_DELETED = "CLOUDFLARE_CONNECTION_DELETED";
    public static final String AUDIT_FIELD_TEAM_DOMAIN = "teamDomain";
    public static final String AUDIT_FIELD_AUD_TAG = "audTag";

    // ── Constraints ─────────────────────────────────────────────────────────
    // Back the one-connection and one-organization-per-application checks against a concurrent write.
    public static final String ORGANIZATION_UNIQUE_CONSTRAINT = "cloudflare_connections_organization_id_uk";
    public static final String AUD_TAG_UNIQUE_CONSTRAINT = "cloudflare_connections_aud_tag_uk";
}
