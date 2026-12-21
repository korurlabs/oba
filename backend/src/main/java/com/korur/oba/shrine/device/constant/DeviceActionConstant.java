package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;

/**
 * Paths, budget, request limits, audit and response names of locking and erasing a Mac; the devices
 * path and the device audit names are in {@link DeviceConstant}. Kept final with a private constructor
 * to prevent instantiation or extension.
 */
public final class DeviceActionConstant {

    private DeviceActionConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    public static final String LOCK_PATH = "/{deviceId}/lock";
    public static final String ERASE_PATH = "/{deviceId}/erase";

    // ── Budget ──────────────────────────────────────────────────────────────
    // Locks and erases share one budget per organization, so a stolen OWNER session cannot lock or wipe
    // the fleet at once; unenroll and force-deactivate count against a budget of their own, so a fleet
    // retirement never blocks the lock of a lost Mac.
    public static final int ACTIONS_PER_WINDOW = 3;
    public static final Duration ACTION_WINDOW = Duration.ofHours(1);
    public static final String DESTRUCTIVE_ACTION_LOCK_KEY = "ulak-destructive:%s";
    public static final List<DeviceCommandRequestType> BUDGET_REQUEST_TYPES =
            List.of(DeviceCommandRequestType.DEVICE_LOCK, DeviceCommandRequestType.ERASE_DEVICE);
    // A lost Mac may stay offline for days; past this the missed action is reported, never cancelled.
    public static final Duration ACTION_DEADLINE = Duration.ofDays(7);

    // ── Request ─────────────────────────────────────────────────────────────
    // The width of devices.serial_number.
    public static final int SERIAL_NUMBER_MAX_LENGTH = 64;
    public static final int REASON_MAX_LENGTH = 500;
    // Kept short so it fits the Mac's lock screen.
    public static final int MESSAGE_MAX_LENGTH = 200;
    public static final String RESPONSE_LOCK_QUEUED = "Device lock queued successfully";
    public static final String RESPONSE_ERASE_QUEUED = "Device erase queued successfully";

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ACTION_DEVICE_LOCKED = "DEVICE_LOCKED";
    public static final String AUDIT_ACTION_DEVICE_ERASED = "DEVICE_ERASED";
    public static final String AUDIT_FIELD_COMMAND_UUID = "commandUuid";
    public static final String AUDIT_FIELD_REASON = "reason";

    // ── Owner email ─────────────────────────────────────────────────────────
    public static final String EMAIL_VARIABLE_REQUESTED_BY = "requestedBy";
    public static final String EMAIL_VARIABLE_DEVICE_NAME = "deviceName";
    public static final String EMAIL_VARIABLE_SERIAL_NUMBER = "serialNumber";
}
