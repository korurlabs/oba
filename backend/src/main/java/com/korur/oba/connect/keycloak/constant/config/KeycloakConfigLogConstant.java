package com.korur.oba.connect.keycloak.constant.config;

/**
 * Purpose:
 * Log messages of the Korur login's configuration. They name environment variables, never their values.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class KeycloakConfigLogConstant {

    private KeycloakConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CREATING_CLIENT = "Creating the registration token client of the Korur login";
    public static final String CLIENT_CREATED = "Registration token client of the Korur login created";
    public static final String REGISTRAR_ENABLED = "Korur login enabled: registration tokens can be requested for Macs";
    public static final String REGISTRAR_DISABLED = "Korur login disabled: none of its settings is set";
    public static final String REGISTRAR_INCOMPLETE =
            "Korur login disabled: these settings are missing or invalid, so no Mac gets its login profile: {}";
}
