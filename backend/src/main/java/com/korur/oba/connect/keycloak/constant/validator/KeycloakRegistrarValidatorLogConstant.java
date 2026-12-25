package com.korur.oba.connect.keycloak.constant.validator;

/**
 * Purpose:
 * Log messages of the registration token checks. They name settings and paths, never a token, the client secret,
 * an organization or a Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class KeycloakRegistrarValidatorLogConstant {

    private KeycloakRegistrarValidatorLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECKING_SETTINGS = "Checking the settings of the Korur login";
    public static final String SETTINGS_CHECKED = "Settings of the Korur login checked";
    public static final String NOT_CONFIGURED =
            "No registration token can be requested, these settings of the Korur login are missing or invalid: {}";
    public static final String CHECKING_SERVED = "Checking that the organization may register Macs at its issuer";
    public static final String SERVED_CHECKED = "The organization may register Macs at its issuer";
    public static final String NOT_SERVED = "No registration token for an organization at its issuer: check {} and {}";
    public static final String CHECKING_ANSWER = "Checking Keycloak's answer: path={}";
    public static final String ANSWER_CHECKED = "Keycloak's answer checked: path={}";
    public static final String ANSWER_INCOMPLETE = "Keycloak's answer misses a token or a future expiry: path={}";
}
