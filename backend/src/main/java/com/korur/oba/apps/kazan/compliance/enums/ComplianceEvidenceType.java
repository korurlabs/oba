package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Where a piece of evidence comes from. Each type has its own source: one column
 * for the record types, shrine attachments for FILE.
 */
public enum ComplianceEvidenceType {

    // A pull request share of the organization, referenced by the pull_request_id column.
    PULL_REQUEST,

    // A ticket of the organization, incidents included, referenced by the ticket_id column.
    TICKET,

    // A backup run of the organization, referenced by the backup_run_id column.
    BACKUP_RUN,

    // One or more files, attached as shrine attachments with entity type EVIDENCE.
    FILE
}
