package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Keys and values of the firewall, passcode and FileVault profiles Ulak builds from the device baseline, as Apple's
 * configuration profile reference names them.
 *
 * Bigger picture:
 * The profile identifiers themselves live in {@link DeviceConstant}, because Kazan's baseline profile rule
 * checks them too. The keys and values every profile and payload carries are shared with the enrollment
 * profile in {@link com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class DeviceBaselineProfileConstant {

    private DeviceBaselineProfileConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Payload UUIDs ───────────────────────────────────────────────────────
    // A payload UUID is derived from the organization and the payload identifier, so an unchanged baseline
    // builds the same bytes and keeps its stored version.
    public static final String PAYLOAD_UUID_NAME_FORMAT = "%s:%s";

    // ── Firewall profile ────────────────────────────────────────────────────
    public static final String FIREWALL_PROFILE_DISPLAY_NAME = "Ulak firewall";
    public static final String FIREWALL_PROFILE_DESCRIPTION = "Keeps the macOS application firewall on, in "
            + "stealth mode, as the organization's device baseline requires.";
    public static final String FIREWALL_PAYLOAD_TYPE = "com.apple.security.firewall";
    public static final String FIREWALL_PAYLOAD_IDENTIFIER = "com.korur.ulak.baseline.firewall.settings";
    public static final String FIREWALL_PAYLOAD_DISPLAY_NAME = "Firewall";
    public static final String KEY_ENABLE_FIREWALL = "EnableFirewall";
    public static final String KEY_ENABLE_STEALTH_MODE = "EnableStealthMode";
    public static final String KEY_BLOCK_ALL_INCOMING = "BlockAllIncoming";

    // ── Passcode profile ────────────────────────────────────────────────────
    public static final String PASSCODE_PROFILE_DISPLAY_NAME = "Ulak screen lock and password";
    public static final String PASSCODE_PROFILE_DESCRIPTION = "Locks the screen after the idle time and asks for "
            + "the password length the organization's device baseline sets.";
    public static final String PASSCODE_PAYLOAD_TYPE = "com.apple.mobiledevice.passwordpolicy";
    public static final String PASSCODE_PAYLOAD_IDENTIFIER = "com.korur.ulak.baseline.passcode.policy";
    public static final String PASSCODE_PAYLOAD_DISPLAY_NAME = "Screen lock and password";
    public static final String KEY_FORCE_PIN = "forcePIN";
    public static final String KEY_MIN_LENGTH = "minLength";
    // A length above the policy's minLength limit is enforced by a regular expression with its description.
    public static final String KEY_CUSTOM_REGEX = "customRegex";
    public static final String KEY_PASSWORD_CONTENT_REGEX = "passwordContentRegex";
    public static final String KEY_PASSWORD_CONTENT_DESCRIPTION = "passwordContentDescription";
    // Apple shows the description under this key for every language the dictionary does not name.
    public static final String KEY_DEFAULT_LANGUAGE = "default";
    public static final String PASSWORD_LENGTH_REGEX_FORMAT = "^.{%d,}$";
    public static final String PASSWORD_LENGTH_DESCRIPTION_FORMAT = "The password must be at least %d characters "
            + "long.";
    // macOS reads the idle time before the screen locks in whole minutes.
    public static final String KEY_MAX_INACTIVITY = "maxInactivity";
    public static final int SECONDS_PER_MINUTE = 60;

    // ── FileVault profile ───────────────────────────────────────────────────
    public static final String FILEVAULT_PROFILE_DISPLAY_NAME = "Ulak FileVault";
    public static final String FILEVAULT_PROFILE_DESCRIPTION = "Turns FileVault on at the next login, as the "
            + "organization's device baseline requires.";
    public static final String FILEVAULT_PAYLOAD_TYPE = "com.apple.MCX.FileVault2";
    public static final String FILEVAULT_PAYLOAD_IDENTIFIER = "com.korur.ulak.baseline.filevault.settings";
    public static final String FILEVAULT_PAYLOAD_DISPLAY_NAME = "FileVault";
    public static final String KEY_ENABLE = "Enable";
    public static final String FILEVAULT_ENABLE_ON = "On";
    public static final String KEY_DEFER = "Defer";
    public static final String KEY_DEFER_FORCE_AT_USER_LOGIN_MAX_BYPASS_ATTEMPTS =
            "DeferForceAtUserLoginMaxBypassAttempts";
    // The person may not skip the prompt: the next login turns FileVault on.
    public static final int FILEVAULT_MAX_BYPASS_ATTEMPTS = 0;
    public static final String KEY_USE_RECOVERY_KEY = "UseRecoveryKey";
    public static final String KEY_SHOW_RECOVERY_KEY = "ShowRecoveryKey";

    // ── FileVault escrow profile ────────────────────────────────────────────
    public static final String FILEVAULT_ESCROW_PROFILE_DISPLAY_NAME = "Ulak FileVault key escrow";
    public static final String FILEVAULT_ESCROW_PROFILE_DESCRIPTION = "Encrypts this Mac's FileVault recovery key "
            + "to your organization's escrow certificate, so an owner can unlock it.";
    public static final String ESCROW_CERTIFICATE_PAYLOAD_TYPE = "com.apple.security.pkcs1";
    public static final String ESCROW_CERTIFICATE_PAYLOAD_IDENTIFIER =
            "com.korur.ulak.baseline.filevault-escrow.certificate";
    public static final String ESCROW_CERTIFICATE_PAYLOAD_DISPLAY_NAME = "FileVault escrow certificate";
    public static final String ESCROW_PAYLOAD_TYPE = "com.apple.security.FDERecoveryKeyEscrow";
    public static final String ESCROW_PAYLOAD_IDENTIFIER = "com.korur.ulak.baseline.filevault-escrow.settings";
    public static final String ESCROW_PAYLOAD_DISPLAY_NAME = "FileVault key escrow";
    public static final String KEY_LOCATION = "Location";
    // macOS shows this text to the person when FileVault is turned on.
    public static final String ESCROW_LOCATION = "Your organization's Ulak device management";
    public static final String KEY_ENCRYPT_CERT_PAYLOAD_UUID = "EncryptCertPayloadUUID";
}
