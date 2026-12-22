package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * Path, response and audit names of retiring a Mac; the budget window, the lock key, the deadline and
 * the request limits are shared with locking and erasing in {@link DeviceActionConstant}. Kept final
 * with a private constructor to prevent instantiation or extension.
 */
public final class DeviceRetireConstant {

    private DeviceRetireConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Path and response ───────────────────────────────────────────────────
    public static final String RETIRE_PATH = "/{deviceId}/retire";
    public static final String RESPONSE_RETIRE_QUEUED = "Device retirement queued successfully";

    // ── Retirement asked ───────────────────────────────────────────────────
    // A Mac counts as being retired once its removal was queued, while it waits, is delivered or answered
    // and after its deadline passed, so the OWNER cannot queue a second removal; a removal the Mac refused
    // can be asked again.
    public static final List<DeviceCommandStatus> RETIREMENT_ASKED_STATUSES = List.of(
            DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW,
            DeviceCommandStatus.ACKNOWLEDGED, DeviceCommandStatus.EXPIRED);

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ACTION_DEVICE_RETIRED = "DEVICE_RETIRED";
}
