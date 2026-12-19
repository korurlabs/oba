package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * Where one MDM command queued for a Mac stands, from the queue to the Mac's answer.
 *
 * Bigger picture:
 * Backed by the PostgreSQL enum shrine_device_command_status_enum; a new constant needs a migration
 * that adds the same value.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public enum DeviceCommandStatus {

    // Waiting for the Mac to fetch it.
    QUEUED,

    // Handed to the Mac; its answer has not arrived.
    SENT,

    // The Mac ran the command and returned its result.
    ACKNOWLEDGED,

    // The Mac tried the command and failed; its error chain is stored.
    ERROR,

    // The Mac could not read the command.
    COMMAND_FORMAT_ERROR,

    // The Mac cannot run the command now, for example while locked; it is offered again.
    NOT_NOW,

    // The enrollment the command belongs to ended before the Mac answered.
    CANCELED,

    // The command passed its deadline and is given up.
    EXPIRED
}
