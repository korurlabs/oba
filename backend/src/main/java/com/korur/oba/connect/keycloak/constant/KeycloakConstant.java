package com.korur.oba.connect.keycloak.constant;

/**
 * Purpose:
 * The settings of the service account that asks the realm of the Korur login for the registration tokens of
 * Macs.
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
}
