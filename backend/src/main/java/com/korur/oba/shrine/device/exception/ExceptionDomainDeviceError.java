package com.korur.oba.shrine.device.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Purpose:
 * Domain-specific error codes for devices (DEV), the Macs an organization manages through Ulak.
 *
 * Bigger picture:
 * Codes are namespaced by {@link ExceptionCategory}: DEV_NOT_* for not-found, DEV_VAL_* for a value that
 * breaks a rule, DEV_STA_* for a state that refuses the action, DEV_INT_* for a server fault. Numeric
 * suffixes are append-only: never renumber an existing code, since clients may already match on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-25
 */
public enum ExceptionDomainDeviceError implements ExceptionDomainError {

    // ── Not Found (DEV_NOT) ─────────────────────────────────────────────────
    // Also the answer for a device of another organization, so an id reveals nothing to another tenant.
    NOT_DEVICE_FOUND("DEV_NOT_001", "Device not found.", ExceptionCategory.NOT),
    // An owner must be an active person of the device's organization; a user of another organization
    // answers the same, so the check reveals nothing about other tenants.
    NOT_DEVICE_OWNER_FOUND("DEV_NOT_002", "Owner not found.", ExceptionCategory.NOT),
    // The Mac has not escrowed a FileVault recovery key yet, so there is nothing to reveal.
    NOT_FILEVAULT_KEY_FOUND("DEV_NOT_003", "No FileVault recovery key is escrowed for the device.",
            ExceptionCategory.NOT),
    // Also the answer for a profile of another organization, so an id reveals nothing to another tenant.
    NOT_DEVICE_PROFILE_FOUND("DEV_NOT_004", "Device profile not found.", ExceptionCategory.NOT),
    // A Mac asked for a declaration its organization does not have, or under another class.
    NOT_DECLARATION_FOUND("DEV_NOT_005", "Declaration not found.", ExceptionCategory.NOT),
    // Also the answer for a package of another organization, so an id reveals nothing to another tenant.
    NOT_DEVICE_PACKAGE_FOUND("DEV_NOT_006", "Device package not found.", ExceptionCategory.NOT),
    // The organization's Macs have no Korur login yet, so there are no settings to show or remove.
    NOT_DEVICE_LOGIN_SETTINGS_FOUND("DEV_NOT_007", "Device login settings not found.", ExceptionCategory.NOT),

    // ── Validation (DEV_VAL) ────────────────────────────────────────────────
    // A Mac lists declarations only under the four classes, so a type of another class is never stored.
    VAL_DECLARATION_CLASS_UNKNOWN("DEV_VAL_001",
            "The declaration type does not start with a known declaration class.", ExceptionCategory.VAL),

    // ── Bad request (DEV_API) ───────────────────────────────────────────────
    // A lock or erase names the Mac twice, by id and by the serial typed back, so a wrong row in a list
    // never locks or wipes another Mac.
    API_SERIAL_NUMBER_MISMATCH("DEV_API_001", "The serial number does not match the device.",
            ExceptionCategory.API),
    // A status report is JSON; one that does not parse cannot be stored.
    API_STATUS_REPORT_UNREADABLE("DEV_API_002", "The status report is not readable JSON.", ExceptionCategory.API),

    // ── State (DEV_STA) ─────────────────────────────────────────────────────
    // A command is always sent to the Mac's current enrollment; without one there is nobody to send it to.
    STA_DEVICE_NOT_ENROLLED("DEV_STA_001", "The device has no active enrollment.", ExceptionCategory.STA),
    STA_ENROLLMENT_REQUEST_CLOSED("DEV_STA_002",
            "The enrollment request has expired or was already used for a certificate.", ExceptionCategory.STA),
    // Answered with 410: Ulak manages the Mac, not its users, so no message of a user channel is ever served.
    STA_DEVICE_USER_CHANNEL_UNSUPPORTED("DEV_STA_003", "User channel messages are not supported.",
            ExceptionCategory.STA),
    // A second retirement would queue a second removal and spend the budget for a Mac already leaving.
    STA_DEVICE_RETIREMENT_IN_PROGRESS("DEV_STA_004", "The device is already being retired.",
            ExceptionCategory.STA),
    // A full baseline change from an older copy would silently undo another owner's newer change.
    STA_DEVICE_BASELINE_VERSION_OUTDATED("DEV_STA_005",
            "The device baseline was changed meanwhile; reload it and apply your change again.",
            ExceptionCategory.STA),
    // The operator names the login server and the organizations allowed to register Macs there.
    STA_DEVICE_LOGIN_ISSUER_NOT_SERVED("DEV_STA_006",
            "This server is not set up to register the organization's devices at this issuer.",
            ExceptionCategory.STA),
    // A full change of the login settings from an older copy would silently undo another owner's newer change.
    STA_DEVICE_LOGIN_SETTINGS_VERSION_OUTDATED("DEV_STA_007",
            "The device login settings were changed meanwhile; reload them and apply your change again.",
            ExceptionCategory.STA),

    // ── Internal (DEV_INT) ──────────────────────────────────────────────────
    // Ulak wrote the manifest when the package was saved, so only a damaged row ends here; the Mac is
    // never sent a manifest other than the stored one.
    INT_DEVICE_PACKAGE_MANIFEST_UNREADABLE("DEV_INT_001",
            "The stored manifest of the device package could not be read.", ExceptionCategory.INT),
    // A login profile is queued only for a Mac claimed within the request interval, so only a fault in the
    // delivery ends here; the Mac then gets no profile, and the token issued for it expires unused.
    INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED("DEV_INT_002",
            "The device was not claimed before its login profile was queued.", ExceptionCategory.INT);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainDeviceError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
