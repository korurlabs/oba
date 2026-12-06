package com.korur.oba.apps.kazan.compliance.enums;

/**
 * Where a piece of evidence comes from. Each type has its own source: one column
 * for the record types, shrine attachments for FILE.
 */
public enum ComplianceEvidenceType {

    // A pull request share of the organization, set in pullRequestId.
    PULL_REQUEST,

    // A ticket of the organization, incidents included, set in ticketId.
    TICKET,

    // A backup run of the organization, set in backupRunId.
    BACKUP_RUN,

    // One or more files, attached as shrine attachments with entity type EVIDENCE.
    FILE
}
