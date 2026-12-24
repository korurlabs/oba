package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * Request paths, audit names and limits of the organization's managed Macs.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @updated 2026-12-24
 */
public final class DeviceConstant {

    private DeviceConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    public static final String DEVICES_PATH = "/devices";
    public static final String DEVICE_PATH = "/{deviceId}";
    public static final String OWNER_PATH = "/{deviceId}/owner";
    public static final String COMMANDS_PATH = "/{deviceId}/commands";
    public static final String COMMANDS_REFRESH_PATH = "/{deviceId}/commands/refresh";
    public static final String INSTALLED_APPS_PATH = "/{deviceId}/installed-apps";
    public static final String PROFILES_PATH = "/{deviceId}/profiles";
    public static final String FINDINGS_PATH = "/findings";
    public static final String DEVICE_FINDINGS_PATH = "/{deviceId}/findings";

    // ── Entity fields the list filters and sorts by ─────────────────────────
    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_SERIAL_NUMBER = "serialNumber";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_MODEL = "model";
    public static final String FIELD_OS_VERSION = "osVersion";
    public static final String FIELD_OWNER_USER_ID = "ownerUserId";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_LAST_CHECK_IN_AT = "lastCheckInAt";
    public static final String FIELD_CREATED_AT = "createdAt";

    // ── Command fields the command history sorts by ────────────────────────
    public static final String FIELD_REQUEST_TYPE = "requestType";
    public static final String FIELD_SENT_AT = "sentAt";
    public static final String FIELD_COMPLETED_AT = "completedAt";

    // ── Installed app fields the app list sorts by ─────────────────────────
    public static final String FIELD_BUNDLE_ID = "bundleId";
    public static final String FIELD_VERSION = "version";

    // ── Open findings of a page of the device list ─────────────────────────
    // The largest page of the device list, so one call covers every Mac a page shows.
    public static final int FINDINGS_MAX_DEVICES = 50;
    public static final String FINDINGS_DEVICES_EMPTY_MESSAGE = "Give at least one device id";
    public static final String FINDINGS_DEVICES_SIZE_MESSAGE = "Give at most 50 device ids";
    public static final String FINDINGS_DEVICE_NULL_MESSAGE = "A device id can not be empty";

    // ── List search ─────────────────────────────────────────────────────────
    public static final int SEARCH_MAX_LENGTH = 100;
    public static final String SEARCH_BLANK_MESSAGE = "Search can not be empty; leave it out to list every device";
    public static final String SEARCH_SIZE_MESSAGE = "Search can not be longer than 100 characters";
    // The width of devices.os_version, so a longer filter can match nothing.
    public static final int OS_VERSION_MAX_LENGTH = 32;
    public static final String OS_VERSION_BLANK_MESSAGE = "macOS version can not be empty; leave it out to list "
            + "every version";
    public static final String OS_VERSION_SIZE_MESSAGE = "macOS version can not be longer than 32 characters";
    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ENTITY_TYPE = "Device";
    public static final String AUDIT_ACTION_OWNER_ASSIGNED = "DEVICE_OWNER_ASSIGNED";
    // The serial names the Mac in the audit trail even after the device row is deleted.
    public static final String AUDIT_FIELD_SERIAL_NUMBER = "serialNumber";
    public static final String AUDIT_FIELD_OWNER_USER_ID = "ownerUserId";

    // ── Baseline profiles ───────────────────────────────────────────────────
    // Fixed PayloadIdentifiers: a changed baseline replaces the profile already installed on a Mac.
    public static final String BASELINE_FIREWALL_PROFILE_IDENTIFIER = "com.korur.ulak.baseline.firewall";
    public static final String BASELINE_PASSCODE_PROFILE_IDENTIFIER = "com.korur.ulak.baseline.passcode";
    public static final String BASELINE_FILEVAULT_PROFILE_IDENTIFIER = "com.korur.ulak.baseline.filevault";
    // The escrow payload has its own profile, so a baseline without FileVault never removes it from a Mac.
    public static final String BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER =
            "com.korur.ulak.baseline.filevault-escrow";
    // Every profile Ulak builds from the baseline and delivers to each managed Mac: on enrollment, and again when
    // the Mac's profile list lacks one. Kazan's baseline profile rule requires every one of them on a Mac.
    public static final Set<String> BASELINE_PROFILE_IDENTIFIERS = Set.of(BASELINE_FIREWALL_PROFILE_IDENTIFIER,
            BASELINE_PASSCODE_PROFILE_IDENTIFIER, BASELINE_FILEVAULT_PROFILE_IDENTIFIER,
            BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER);
    // The same profiles in the order a Mac installs them: macOS escrows only a recovery key created after the
    // escrow profile is installed, so the escrow profile comes before the FileVault profile.
    public static final List<String> BASELINE_PROFILE_INSTALL_ORDER = List.of(BASELINE_FIREWALL_PROFILE_IDENTIFIER,
            BASELINE_PASSCODE_PROFILE_IDENTIFIER, BASELINE_FILEVAULT_ESCROW_PROFILE_IDENTIFIER,
            BASELINE_FILEVAULT_PROFILE_IDENTIFIER);

    // ── Commands ────────────────────────────────────────────────────────────
    // A command still waiting for the Mac's answer.
    public static final List<DeviceCommandStatus> OPEN_COMMAND_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);

    // ── Limits ──────────────────────────────────────────────────────────────
    // The longest minLength Apple's password policy payload accepts; a longer baseline length is enforced
    // through the payload's customRegex instead, which macOS supports from 14.0.
    public static final int PASSWORD_POLICY_MAX_MIN_LENGTH = 16;
    // The longest address RFC 5321 allows, and the width of devices.suggested_owner_email.
    public static final int SUGGESTED_OWNER_EMAIL_MAX_LENGTH = 254;
}
