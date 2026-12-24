package com.korur.oba.connect.cloudflare.constant.validator;

/**
 * Log message constants of the Cloudflare Access token validator. No message names the token or a claim the
 * caller chose; a refusal names only the check that failed.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareAccessTokenValidatorLogConstant {

    private CloudflareAccessTokenValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String TOKEN_AUTHENTICATING = "Authenticating a Cloudflare Access token";
    public static final String TOKEN_AUTHENTICATED = "Authenticated a Cloudflare Access token: authenticated={}";
    public static final String TOKEN_PARSING = "Parsing the claims of a Cloudflare Access token";
    public static final String TOKEN_MALFORMED = "Cloudflare Access token refused: malformed";
    public static final String APPLICATION_FINDING = "Finding the Cloudflare connection of an Access token";
    public static final String APPLICATION_UNKNOWN = "Cloudflare Access token refused: no connection matches it";
    public static final String TOKEN_VERIFYING = "Verifying a Cloudflare Access token of team {}";
    public static final String CERTS_FAILED = "Reading the Access keys of team {} failed";
    public static final String TOKEN_KEYS_RATE_LIMITED =
            "Cloudflare Access token of team {} refused: unknown key id and the key read is rate limited";
    public static final String TOKEN_REFUSED = "Cloudflare Access token of team {} refused: {}";
}
