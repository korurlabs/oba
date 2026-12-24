package com.korur.oba.shrine.device.constant;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * Purpose:
 * Holds the defaults of the device baseline, which apply to an organization that has not set its own.
 *
 * Bigger picture:
 * The defaults are a safe fleet from the first Mac on: FileVault and firewall enforced, a five-minute screen lock,
 * twelve-character passwords, two weeks to install a security release and macOS 14 or later.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
public final class DeviceBaselineConstant {

    private DeviceBaselineConstant() {
        // Private constructor to prevent instantiation
    }

    public static final boolean DEFAULT_FILEVAULT_REQUIRED = true;
    public static final boolean DEFAULT_FIREWALL_ENABLED = true;
    public static final int DEFAULT_SCREEN_LOCK_SECONDS = 300;
    public static final int DEFAULT_MINIMUM_PASSWORD_LENGTH = 12;
    public static final int DEFAULT_UPDATE_DEADLINE_DAYS = 14;
    public static final String DEFAULT_MINIMUM_MACOS_VERSION = "14.0";

    // ── Path ────────────────────────────────────────────────────────────────
    public static final String DEVICE_BASELINE_PATH = "/device-baseline";

    // ── Lock ────────────────────────────────────────────────────────────────
    // One advisory lock per organization, so parallel changes of its baseline run one after another.
    public static final String BASELINE_LOCK_KEY = "ulak-baseline:%s";

    // ── Bounds ──────────────────────────────────────────────────────────────
    // Wider bounds allow a baseline that protects nothing, narrower ones refuse settings some teams use.
    public static final int SCREEN_LOCK_SECONDS_MIN = 60;
    public static final int SCREEN_LOCK_SECONDS_MAX = 3600;
    public static final int MINIMUM_PASSWORD_LENGTH_MIN = 8;
    public static final int MINIMUM_PASSWORD_LENGTH_MAX = 64;
    public static final int UPDATE_DEADLINE_DAYS_MIN = 1;
    public static final int UPDATE_DEADLINE_DAYS_MAX = 30;
    // A macOS version of two or three numbers, such as 14.0 or 15.1.2, as device_baselines accepts.
    public static final String MINIMUM_MACOS_VERSION_REGEX = "^[0-9]{1,2}(\\.[0-9]{1,2}){1,2}$";
    public static final String SCREEN_LOCK_SECONDS_RANGE_MESSAGE = "Screen lock must be between 60 and 3600 seconds";
    public static final String MINIMUM_PASSWORD_LENGTH_RANGE_MESSAGE =
            "Minimum password length must be between 8 and 64 characters";
    public static final String UPDATE_DEADLINE_DAYS_RANGE_MESSAGE = "Update deadline must be between 1 and 30 days";
    public static final String MINIMUM_MACOS_VERSION_REQUIRED_MESSAGE = "Minimum macOS version can not be empty";
    public static final String MINIMUM_MACOS_VERSION_FORMAT_MESSAGE =
            "Minimum macOS version must be two or three numbers separated by dots, such as 14.0";

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ENTITY_TYPE = "DeviceBaseline";
    public static final String AUDIT_ACTION_BASELINE_CHANGED = "DEVICE_BASELINE_CHANGED";
    public static final String AUDIT_FIELD_FILEVAULT_REQUIRED = "fileVaultRequired";
    public static final String AUDIT_FIELD_FIREWALL_ENABLED = "firewallEnabled";
    public static final String AUDIT_FIELD_SCREEN_LOCK_SECONDS = "screenLockSeconds";
    public static final String AUDIT_FIELD_MINIMUM_PASSWORD_LENGTH = "minimumPasswordLength";
    public static final String AUDIT_FIELD_UPDATE_DEADLINE_DAYS = "updateDeadlineDays";
    public static final String AUDIT_FIELD_MINIMUM_MACOS_VERSION = "minimumMacosVersion";

    // ── Version ─────────────────────────────────────────────────────────────
    // The defaults have no row, so they carry version 0; a stored row starts at 1, so a change made from the
    // defaults after another owner stored the first row is refused.
    public static final long DEFAULTS_VERSION = 0L;

    // ── Email ───────────────────────────────────────────────────────────────
    public static final String EMAIL_VARIABLE_CHANGED_BY = "changedBy";

    // ── Delivery to the Macs ────────────────────────────────────────────────
    // A command not yet sent may be replaced; a sent one stays, as the Mac may be running it.
    public static final List<DeviceCommandStatus> WAITING_COMMAND_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.NOT_NOW);
}
