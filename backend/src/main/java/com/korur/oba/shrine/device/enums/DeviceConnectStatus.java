package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * The Status values a managed Mac sends on its connect path that Ulak acts on.
 *
 * Bigger picture:
 * Idle asks for the next command; every other status reports on the command the Mac was given last.
 * Each value carries the Status string the Mac writes, so the plist reader maps a body to a value
 * without a second table. A status that is not listed is refused before it reaches the device domain.
 * Not stored in the database.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum DeviceConnectStatus implements DeviceMessageKind {

    // The Mac has nothing to report and asks for its next command.
    IDLE("Idle"),

    // The Mac ran the command; the body holds its result.
    ACKNOWLEDGED("Acknowledged"),

    // The Mac tried the command and failed; the body holds its ErrorChain.
    ERROR("Error"),

    // The Mac could not read the command.
    COMMAND_FORMAT_ERROR("CommandFormatError"),

    // The Mac cannot run the command now, for example while its screen is locked, and connects again when
    // it can.
    NOT_NOW("NotNow");

    private final String status;

    DeviceConnectStatus(String status) {
        this.status = status;
    }

    /**
     * Purpose:
     * Returns the Status string the Mac writes for this status.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the Status value
     */
    public String getStatus() {
        return status;
    }
}
