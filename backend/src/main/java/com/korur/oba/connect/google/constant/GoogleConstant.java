package com.korur.oba.connect.google.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Purpose:
 * The settings of the deployment's one Google connection: where they are bound, the environment variables an
 * operator sets, and the shape each value must have before it can become part of a request to Google. Also the
 * addresses, values and limits of the two calls that sign in to Google without a stored key.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-31
 */
public final class GoogleConstant {

    private GoogleConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.google";
    // Stands for all settings in a log line or debug view, because each value identifies the Google project or the
    // Analytics property.
    public static final String PROPERTIES_HIDDEN_TEXT = "GoogleConnectionProperties[values hidden]";

    // The environment variables an operator sets, named in the log when one is missing; never their values.
    public static final String PROVIDER_AUDIENCE_KEY = "OBA_GOOGLE_PROVIDER_AUDIENCE";
    public static final String SERVICE_ACCOUNT_KEY = "OBA_GOOGLE_SERVICE_ACCOUNT";
    public static final String ANALYTICS_PROPERTY_ID_KEY = "OBA_GOOGLE_ANALYTICS_PROPERTY_ID";
    public static final String ISSUER_URL_KEY = "OBA_OIDC_ISSUER_URL";

    // The shape of a whole value, for Matcher.matches(): find() would accept text around a valid value.
    public static final Pattern PROVIDER_AUDIENCE_PATTERN = Pattern.compile("//iam\\.googleapis\\.com/projects/[0-9]++"
            + "/locations/global/workloadIdentityPools/[a-z0-9-]++/providers/[a-z0-9-]++");
    // A project may hold dots, but at most ten dotted parts: Java matches a repeated group recursively, so without
    // the limit a very long value would end the startup check with a StackOverflowError.
    public static final Pattern SERVICE_ACCOUNT_PATTERN = Pattern.compile(
            "[a-z0-9-]++@[a-z0-9-]++(?:\\.[a-z0-9-]++){0,9}\\.iam\\.gserviceaccount\\.com");
    // Digits only, so a measurement id (G-...) or text that could change a URL is refused.
    public static final Pattern ANALYTICS_PROPERTY_ID_PATTERN = Pattern.compile("[0-9]{1,20}+");

    // Fixed addresses, so no setting can send an assertion or a token to another host.
    public static final String TOKEN_EXCHANGE_URL = "https://sts.googleapis.com/v1/token";
    // The account stays a URI variable, so metrics carry this template instead of the address.
    public static final String SERVICE_ACCOUNT_TOKEN_URL = "https://iamcredentials.googleapis.com/v1/projects/-"
            + "/serviceAccounts/{serviceAccount}:generateAccessToken";

    // The identity the operator lets act as the service account; changing it breaks every existing setup.
    public static final String ASSERTION_SUBJECT = "oba:deployment:connection:google";

    // The token exchange of OAuth 2.0, RFC 8693.
    public static final String GRANT_TYPE_TOKEN_EXCHANGE = "urn:ietf:params:oauth:grant-type:token-exchange";
    public static final String TOKEN_TYPE_ACCESS_TOKEN = "urn:ietf:params:oauth:token-type:access_token";
    public static final String TOKEN_TYPE_JWT = "urn:ietf:params:oauth:token-type:jwt";
    // Only for the federated token: the one scope Google accepts from the caller of generateAccessToken.
    public static final String FEDERATED_TOKEN_SCOPE = "https://www.googleapis.com/auth/cloud-platform";
    // The service account token can read Analytics and nothing else.
    public static final List<String> SERVICE_ACCOUNT_TOKEN_SCOPES =
            List.of("https://www.googleapis.com/auth/analytics.readonly");

    // The names of the two calls in the log, so an operator knows which part of the setup in Google to correct.
    public static final String STEP_TOKEN_EXCHANGE = "token exchange";
    public static final String STEP_SERVICE_ACCOUNT_TOKEN = "service account token";

    // Visible ASCII, for Matcher.matches(): the HTTP client quotes any other header value in its exception.
    public static final Pattern TOKEN_PATTERN = Pattern.compile("[!-~]++");

    // Both answers are a few kilobytes at most; a larger one is not Google's.
    public static final int MAX_ANSWER_BYTES = 64 * 1024;
    // A slow or silent Google must not hold the calling thread.
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    // Attempts of one call, the first included; the wait doubles after each failed attempt.
    public static final int MAX_ATTEMPTS = 3;
    public static final Duration FIRST_BACKOFF = Duration.ofSeconds(1);
}
