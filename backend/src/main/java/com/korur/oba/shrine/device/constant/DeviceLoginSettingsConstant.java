package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Path, audit fields and request rules of an organization's Mac login settings.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class DeviceLoginSettingsConstant {

    private DeviceLoginSettingsConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Admin API path.
    public static final String DEVICE_LOGIN_SETTINGS_PATH = "/device-login-settings";

    // One lock per organization, so parallel changes of its settings run one after the other.
    public static final String SETTINGS_LOCK_KEY = "ulak-login-settings:%s";

    // The version a change sends while the organization has no settings; a stored row starts at 1.
    public static final long NO_SETTINGS_VERSION = 0L;

    // Audit of saved and removed settings; neither value is a secret.
    public static final String AUDIT_ENTITY_TYPE = "DeviceLoginSettings";
    public static final String AUDIT_ACTION_SETTINGS_SAVED = "DEVICE_LOGIN_SETTINGS_SAVED";
    public static final String AUDIT_ACTION_SETTINGS_REMOVED = "DEVICE_LOGIN_SETTINGS_REMOVED";
    public static final String AUDIT_FIELD_ISSUER = "issuer";
    public static final String AUDIT_FIELD_TEAM_ID = "teamId";

    // Request rules: the issuer of a Keycloak realm over HTTPS, without user info, query, fragment or a
    // trailing slash, and a team id as Apple issues it.
    public static final int ISSUER_MAX = 512;
    public static final String ISSUER_REGEX =
            "^https://[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?(:[0-9]{1,5})?/realms/[A-Za-z0-9._-]+$";
    public static final String TEAM_ID_REGEX = "^[A-Z0-9]{10}$";
    public static final String ISSUER_FORMAT_MESSAGE =
            "Issuer must be the HTTPS address of a realm, such as https://auth.example.com/realms/staff";
    public static final String TEAM_ID_FORMAT_MESSAGE = "Team ID must be 10 uppercase letters or digits";
}
