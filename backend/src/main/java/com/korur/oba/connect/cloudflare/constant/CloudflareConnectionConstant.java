package com.korur.oba.connect.cloudflare.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Request paths, value formats, audit names, constraint names and Access token rules of an organization's
 * Cloudflare connection.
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
    // Every stored team domain ends in this suffix, so the Zero Trust team name is what comes before it.
    public static final String TEAM_DOMAIN_SUFFIX = ".cloudflareaccess.com";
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

    // ── Access tokens ───────────────────────────────────────────────────────
    // Access issues its tokens as https://{team domain}, and the team domain is the issuer without this prefix.
    public static final String ISSUER_PREFIX = "https://";
    // Where Access publishes the public keys of a team; it rotates them, so they are cached and re-read for an
    // unknown key id.
    public static final String CERTS_URL_FORMAT = "https://%s/cdn-cgi/access/certs";
    // Clock difference allowed between Access and Oba on exp and nbf; small, as a stolen token stays short-lived.
    public static final Duration TOKEN_CLOCK_SKEW = Duration.ofSeconds(30);
    // Access names one audience; a few are read at most, so a crafted token cannot make many connection lookups.
    public static final int TOKEN_MAX_AUDIENCES = 5;
    // The key read runs while Cloudflare waits for scores, so it fails fast rather than hold the request.
    public static final int CERTS_CONNECT_TIMEOUT_MILLIS = 5_000;
    public static final int CERTS_READ_TIMEOUT_MILLIS = 5_000;
    // A key set holds a few public keys, a few KiB; a larger answer is refused rather than read into memory.
    public static final int CERTS_SIZE_LIMIT_BYTES = 64 * 1024;
    // At most two key reads per team and application in this interval, so tokens with made-up key ids cannot
    // make Oba read Cloudflare's keys once per request.
    public static final Duration CERTS_REFRESH_MIN_INTERVAL = Duration.ofSeconds(30);
    // A stored team domain passed its pattern on save, so an address that does not form is a broken invariant.
    public static final String CERTS_URL_INVALID_MESSAGE = "Stored Cloudflare team domain does not form a key set address";
}
