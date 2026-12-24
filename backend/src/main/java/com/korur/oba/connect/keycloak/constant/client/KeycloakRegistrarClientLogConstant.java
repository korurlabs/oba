package com.korur.oba.connect.keycloak.constant.client;

/**
 * Purpose:
 * Log messages of the registration token client. They never carry a token, the client secret, an answer's body,
 * an organization or a Mac's serial number or hardware UUID.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class KeycloakRegistrarClientLogConstant {

    private KeycloakRegistrarClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String CHECKING_REGISTRATION = "Checking whether Macs may be registered at the issuer";
    public static final String REGISTRATION_CHECKED = "Checked whether Macs may be registered: allowed={}";
    public static final String CHECKING_SETTINGS = "Checking the settings and served organizations of the service account";
    public static final String SETTINGS_CHECKED = "Checked the settings and the served organizations: serves={}";
    public static final String REQUESTING_TOKEN = "Requesting a registration token for a Mac";
    public static final String TOKEN_RECEIVED = "Received a registration token for a Mac: expiresAt={}";
    public static final String BUILDING_HEADERS = "Building the headers of a Keycloak request: path={}";
    public static final String HEADERS_BUILT = "Headers of a Keycloak request built: path={}";
    public static final String BUILDING_FORM = "Building the client credentials form";
    public static final String FORM_BUILT = "Client credentials form built";
    public static final String SENDING_REQUEST = "Sending a request to Keycloak: path={}";
    public static final String REQUEST_SENT = "Keycloak answered a request: path={}";
    public static final String READING_ANSWER = "Reading Keycloak's answer: path={}";
    public static final String ANSWER_READ = "Keycloak's answer read: path={}";
    public static final String STATUS_REFUSED = "Keycloak refused a request: path={}, status={}";
    public static final String UNREACHABLE = "Keycloak could not be reached: path={}, cause={}";
    public static final String ANSWER_TOO_LARGE = "Keycloak's answer is larger than {} bytes: path={}";
    public static final String ANSWER_UNREADABLE = "Keycloak's answer is not the expected JSON: path={}, cause={}";
}
