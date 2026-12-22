package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Purpose:
 * Names where an evidence item comes from. Each type has its own source: one column
 * for the record types, shrine attachments for FILE.
 *
 * Bigger picture:
 * Decides which source the evidence service checks and which source the response
 * shows, so evidence always points at a real record of the organization or at its
 * own files.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-22
 */
public enum ComplianceEvidenceType {

    // A pull request share of the organization, referenced by the pull_request_id column.
    PULL_REQUEST,

    // A ticket of the organization, incidents included, referenced by the ticket_id column.
    TICKET,

    // A DRILL ticket of the organization that a person ran, referenced by the ticket_id column like TICKET.
    DRILL,

    // A backup run of the organization, referenced by the backup_run_id column.
    BACKUP_RUN,

    // A device posture snapshot of one check of a managed Mac, referenced by the device_posture_snapshot_id column.
    // Kazan records it itself after each check; a member can neither create nor edit it.
    DEVICE_POSTURE,

    // One or more files, attached as shrine attachments with entity type EVIDENCE.
    FILE
}
