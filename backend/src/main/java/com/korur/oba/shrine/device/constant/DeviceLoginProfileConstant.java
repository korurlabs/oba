package com.korur.oba.shrine.device.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Purpose:
 * Keys and fixed values of the profile that gives one Mac its Korur login. Every key in this class that is
 * not marked as read by the extension is Apple's, spelled as Apple's payload references spell it:
 * https://github.com/apple/device-management/blob/release/mdm/profiles/com.apple.extensiblesso.yaml and
 * https://github.com/apple/device-management/blob/release/mdm/profiles/com.apple.associated-domains.yaml.
 *
 * Bigger picture:
 * macOS ignores a key it does not know without an error, so a misspelled key would only show on a real Mac
 * as a login that never starts. The profile and payload identifiers are the same on every Mac of every
 * organization, so a newer profile for a Mac replaces the one it has, as the repair of a Mac needs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
public final class DeviceLoginProfileConstant {

    private DeviceLoginProfileConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // The login app, its extension and the Keycloak client they sign in with.
    public static final String LOGIN_APP_IDENTIFIER = "com.korur.login";
    public static final String LOGIN_EXTENSION_IDENTIFIER = "com.korur.login.sso";
    public static final String LOGIN_CLIENT_ID = "korur-login-mac";

    // ── Repair ──────────────────────────────────────────────────────────────
    public static final String LOGIN_PROFILE_RENEW_PATH = "/{deviceId}/login-profile/renew";
    // Audited, because the new token lets the Mac register its keys again and ends the sessions on it.
    public static final String AUDIT_ACTION_PROFILE_RENEWED = "DEVICE_LOGIN_PROFILE_RENEWED";

    // ── Delivery ────────────────────────────────────────────────────────────
    // A run every ten minutes bounds how long a new Mac waits; the batch bounds the calls to the login server.
    public static final String DELIVERY_CRON = "${scheduling.ulak-login-profiles.cron:0 5/10 * * * *}";
    public static final int DELIVERY_BATCH_SIZE = 50;
    // A Mac whose token was asked for is left alone this long, whatever came of it.
    public static final Duration REQUEST_INTERVAL = Duration.ofMinutes(30);
    // A profile the Mac refused is sent again after a day, never in a loop.
    public static final Duration RETRY_INTERVAL = Duration.ofHours(24);

    // A Mac lists its apps once a day. One that just accepted the login app is asked again after the time the
    // download takes, then at most once an hour, and after a day the daily list is enough.
    public static final Duration APP_DOWNLOAD_TIME = Duration.ofMinutes(5);
    public static final Duration APP_LIST_INTERVAL = Duration.ofHours(1);
    public static final Duration APP_LIST_PERIOD = Duration.ofHours(24);

    // ── Profile ─────────────────────────────────────────────────────────────
    // Fixed PayloadIdentifier: a new profile with a fresh token replaces the one the Mac has.
    public static final String PROFILE_IDENTIFIER = "com.korur.ulak.login";
    public static final String PROFILE_DISPLAY_NAME = "Korur Login";
    public static final String PROFILE_DESCRIPTION = "Lets you sign in to this Mac with your Korur account.";

    // ── Single sign-on extension payload (com.apple.extensiblesso) ──────────
    public static final String SSO_PAYLOAD_TYPE = "com.apple.extensiblesso";
    public static final String SSO_PAYLOAD_IDENTIFIER = "com.korur.ulak.login.sso";
    public static final String KEY_EXTENSION_IDENTIFIER = "ExtensionIdentifier";
    public static final String KEY_TEAM_IDENTIFIER = "TeamIdentifier";
    public static final String KEY_TYPE = "Type";
    public static final String KEY_URLS = "URLs";
    public static final String KEY_EXTENSION_DATA = "ExtensionData";
    // A key of the payload itself, not of PlatformSSO; macOS 13 and later.
    public static final String KEY_REGISTRATION_TOKEN = "RegistrationToken";
    public static final String KEY_PLATFORM_SSO = "PlatformSSO";
    public static final String TYPE_REDIRECT = "Redirect";
    // Every address of the realm starts with the issuer and a slash.
    public static final String URL_PREFIX_FORMAT = "%s/";
    // Keys of ExtensionData: read by the login extension, not by macOS.
    public static final String EXTENSION_DATA_ISSUER = "issuer";
    public static final String EXTENSION_DATA_CLIENT_ID = "clientId";

    // ── PlatformSSO dictionary ──────────────────────────────────────────────
    public static final String KEY_AUTHENTICATION_METHOD = "AuthenticationMethod";
    public static final String KEY_USE_SHARED_DEVICE_KEYS = "UseSharedDeviceKeys";
    public static final String KEY_ENABLE_REGISTRATION_DURING_SETUP = "EnableRegistrationDuringSetup";
    public static final String KEY_ACCOUNT_DISPLAY_NAME = "AccountDisplayName";
    public static final String KEY_TOKEN_TO_USER_MAPPING = "TokenToUserMapping";
    public static final String KEY_ACCOUNT_NAME = "AccountName";
    public static final String KEY_FULL_NAME = "FullName";
    // The user's key lives in the Secure Enclave and is unlocked with Touch ID or the Mac's password.
    public static final String AUTHENTICATION_METHOD_SECURE_ENCLAVE = "UserSecureEnclaveKey";
    public static final String ACCOUNT_DISPLAY_NAME = "Korur";
    // Claims of the identity token the local account takes its names from.
    public static final String CLAIM_ACCOUNT_NAME = "preferred_username";
    public static final String CLAIM_FULL_NAME = "name";

    // ── Associated domains payload (com.apple.associated-domains) ───────────
    public static final String DOMAINS_PAYLOAD_TYPE = "com.apple.associated-domains";
    public static final String DOMAINS_PAYLOAD_IDENTIFIER = "com.korur.ulak.login.domains";
    public static final String DOMAINS_PAYLOAD_DISPLAY_NAME = "Korur Login addresses";
    public static final String KEY_CONFIGURATION = "Configuration";
    public static final String KEY_APPLICATION_IDENTIFIER = "ApplicationIdentifier";
    public static final String KEY_ASSOCIATED_DOMAINS = "AssociatedDomains";
    // An app is named by its team and bundle id; the host serves the authentication service of a redirect
    // extension.
    public static final String APPLICATION_IDENTIFIER_FORMAT = "%s.%s";
    public static final String AUTH_SERVICE_FORMAT = "authsrv:%s";
    // Names no value, because the message may reach an error tracker.
    public static final String ISSUER_WITHOUT_HOST_MESSAGE = "The login issuer has no host";
}
