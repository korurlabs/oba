package com.korur.oba.connect.keycloak.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Purpose:
 * Keycloak's token endpoint and the registration token endpoint of the Korur login extension, both below the
 * realm's issuer address, the settings of the service account and the limits of every call.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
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

    // The client credentials grant of OAuth 2.0, RFC 6749 section 4.4.
    public static final String GRANT_TYPE_PARAMETER = "grant_type";
    public static final String GRANT_TYPE_CLIENT_CREDENTIALS = "client_credentials";

    // Both answers are a few hundred bytes to a few kilobytes; a larger one is not Keycloak's.
    public static final int MAX_ANSWER_BYTES = 64 * 1024;
    // A slow or silent login server must not hold the thread that asks for a token.
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
}
