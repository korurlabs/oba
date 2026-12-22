package com.korur.oba.shrine.device.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Paths, budget, audit and email names of revealing a Mac's secret; the devices path and the device
 * audit names are in {@link DeviceConstant}. Kept final with a private constructor to prevent
 * instantiation or extension.
 */
public final class DeviceSecretRevealConstant {

    private DeviceSecretRevealConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Paths ───────────────────────────────────────────────────────────────
    public static final String FILEVAULT_KEY_REVEAL_PATH = "/{deviceId}/filevault-key/reveal";

    // ── Budget ──────────────────────────────────────────────────────────────
    // Enough for a few locked-out users in one hour; a stolen OWNER session reads at most this many.
    public static final int REVEALS_PER_WINDOW = 5;
    public static final Duration REVEAL_WINDOW = Duration.ofHours(1);
    public static final String REVEAL_LOCK_KEY = "ulak-reveal:%s";

    // ── Request ─────────────────────────────────────────────────────────────
    public static final int REASON_MAX_LENGTH = 500;
    public static final String RESPONSE_FILEVAULT_KEY_REVEALED = "FileVault recovery key revealed successfully";

    // ── Response headers ────────────────────────────────────────────────────
    // HTTP/1.0 caches ignore Cache-Control; these match the headers Spring Security sets on every
    // other answer, which it leaves out once a controller sets Cache-Control itself.
    public static final String PRAGMA_NO_CACHE = "no-cache";
    public static final String EXPIRES_ALREADY = "0";

    // ── Recovery key ────────────────────────────────────────────────────────
    // A personal recovery key is 24 letters and digits in six hyphenated groups of four, the form the
    // user types at the Mac's unlock screen.
    public static final Pattern RECOVERY_KEY_FORMAT = Pattern.compile("[A-Z0-9]{4}(?:-[A-Z0-9]{4}){5}");

    // ── Audit ───────────────────────────────────────────────────────────────
    public static final String AUDIT_ACTION_FILEVAULT_KEY_REVEALED = "DEVICE_FILEVAULT_KEY_REVEALED";
    public static final String AUDIT_FIELD_REASON = "reason";
    public static final String AUDIT_FIELD_ROTATION_REQUESTED = "rotationRequested";

    // ── Email ───────────────────────────────────────────────────────────────
    public static final String EMAIL_VARIABLE_REVEALED_BY = "revealedBy";
    public static final String EMAIL_VARIABLE_DEVICE_NAME = "deviceName";
    public static final String EMAIL_VARIABLE_SERIAL_NUMBER = "serialNumber";
    public static final String EMAIL_VARIABLE_REASON = "reason";
}
