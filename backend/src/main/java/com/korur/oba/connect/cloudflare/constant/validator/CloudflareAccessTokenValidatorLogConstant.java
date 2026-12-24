package com.korur.oba.connect.cloudflare.constant.validator;

/**
 * Log message constants of the Cloudflare Access token validator. No message names the token, a claim the
 * caller chose or the team domain, which identifies the organization's Cloudflare account; a message names at
 * most the id of the matched connection, and a refusal names only the check that failed.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class CloudflareAccessTokenValidatorLogConstant {

    private CloudflareAccessTokenValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String TOKEN_AUTHENTICATING = "Authenticating a Cloudflare Access token";
    public static final String TOKEN_AUTHENTICATED = "Authenticated a Cloudflare Access token: authenticated={}";
    public static final String TOKEN_PARSING = "Parsing the claims of a Cloudflare Access token";
    public static final String TOKEN_PARSED = "Parsed the claims of a Cloudflare Access token";
    public static final String TOKEN_MISSING = "Cloudflare Access token refused: missing";
    public static final String TOKEN_MALFORMED = "Cloudflare Access token refused: malformed";
    public static final String APPLICATION_FINDING = "Finding the Cloudflare connection of an Access token";
    public static final String APPLICATION_FOUND = "Found the Cloudflare connection {} of an Access token";
    public static final String APPLICATION_UNKNOWN = "Cloudflare Access token refused: no connection matches it";
    public static final String DECODER_SKIPPED = "No Access token decoder selected: no connection matches the token";
    public static final String DECODER_SELECTING = "Selecting the Access token decoder of Cloudflare connection {}";
    public static final String DECODER_SELECTED =
            "Selected the Access token decoder of Cloudflare connection {}: created={}";
    public static final String CERTS_URL_INVALID = "Key set address of Cloudflare connection {} does not form";
    public static final String VERIFICATION_SKIPPED =
            "Cloudflare Access token not verified: no connection matches it";
    public static final String TOKEN_VERIFYING = "Verifying a Cloudflare Access token of connection {}";
    public static final String TOKEN_VERIFIED = "Verified a Cloudflare Access token of connection {}";
    public static final String CERTS_FAILED = "Reading the Access keys of Cloudflare connection {} failed";
    public static final String TOKEN_KEYS_RATE_LIMITED =
            "Cloudflare Access token of connection {} refused: unknown key id and the key read is rate limited";
    public static final String TOKEN_REFUSED = "Cloudflare Access token of connection {} refused: {}";
}
