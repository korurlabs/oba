package com.korur.oba.connect.keycloak.constant;

// 1. Framework-level
import org.springframework.http.HttpStatus;

// 3. Java SDK
import java.time.Duration;
import java.util.Set;

/**
 * Purpose:
 * Keycloak's token endpoint and the registration token endpoint of the Korur login extension, both below the
 * realm's issuer address, the settings of the service account and the limits of every call.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class KeycloakConstant {

    private KeycloakConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.korur-login";
    public static final String HTTPS_PREFIX = "https://";
    public static final String PATH_SEPARATOR = "/";

    // The environment variables an operator sets, named in the log when one is missing; never their values.
    public static final String ISSUER_KEY = "ULAK_LOGIN_REGISTRAR_ISSUER";
    public static final String CLIENT_ID_KEY = "ULAK_LOGIN_REGISTRAR_CLIENT_ID";
    public static final String CLIENT_SECRET_KEY = "ULAK_LOGIN_REGISTRAR_CLIENT_SECRET";
    public static final String ORGANIZATION_IDS_KEY = "ULAK_LOGIN_REGISTRAR_ORGANIZATION_IDS";

    // Paths below the issuer address.
    public static final String TOKEN_PATH = "/protocol/openid-connect/token";
    public static final String REGISTRATION_TOKENS_PATH = "/platform-sso/registration-tokens";

    // The statuses with which the login extension refuses the identity of one Mac on the registration token
    // request. Its contract answers a refusal with the OAuth error body and 400 or 401, and a 401 refuses the
    // service account's access token, so only 400 refuses one Mac. Every other refusal, such as a 401, a 403 for a
    // missing realm role, a 404 for a realm without the extension or a 429, refuses the service for every Mac.
    public static final Set<Integer> MAC_REFUSAL_STATUSES = Set.of(HttpStatus.BAD_REQUEST.value());
    // The sign-in refuses the service account, never one Mac, so none of its statuses refuses one Mac.
    public static final Set<Integer> NO_MAC_REFUSAL_STATUSES = Set.of();

    // The client credentials grant of OAuth 2.0, RFC 6749 section 4.4.
    public static final String GRANT_TYPE_PARAMETER = "grant_type";
    public static final String GRANT_TYPE_CLIENT_CREDENTIALS = "client_credentials";

    // Both answers are a few hundred bytes to a few kilobytes; a larger one is not Keycloak's.
    public static final int MAX_ANSWER_BYTES = 64 * 1024;
    // A slow or silent login server must not hold the thread that asks for a token.
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
}
