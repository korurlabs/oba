package com.korur.oba.shrine.device.constant;

/**
 * Purpose:
 * Keys and values of the firewall and passcode profiles Ulak builds from the device baseline, as Apple's
 * configuration profile reference names them.
 *
 * Bigger picture:
 * The profile identifiers themselves live in {@link DeviceConstant}, because Kazan's baseline profile rule
 * checks them too.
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

    // ── Keys every profile and payload carries ─────────────────────────────
    public static final String KEY_PAYLOAD_TYPE = "PayloadType";
    public static final String KEY_PAYLOAD_VERSION = "PayloadVersion";
    public static final String KEY_PAYLOAD_IDENTIFIER = "PayloadIdentifier";
    public static final String KEY_PAYLOAD_UUID = "PayloadUUID";
    public static final String KEY_PAYLOAD_DISPLAY_NAME = "PayloadDisplayName";
    public static final String KEY_PAYLOAD_DESCRIPTION = "PayloadDescription";
    public static final String KEY_PAYLOAD_SCOPE = "PayloadScope";
    public static final String KEY_PAYLOAD_REMOVAL_DISALLOWED = "PayloadRemovalDisallowed";
    public static final String KEY_PAYLOAD_CONTENT = "PayloadContent";
    public static final String PROFILE_TYPE = "Configuration";
    public static final int PAYLOAD_VERSION = 1;
    // The rules hold for every account on the Mac, not only the one signed in.
    public static final String PROFILE_SCOPE = "System";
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
}
