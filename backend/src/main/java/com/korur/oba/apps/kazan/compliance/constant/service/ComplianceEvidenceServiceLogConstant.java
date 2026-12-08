package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link
 * com.korur.oba.apps.kazan.compliance.service.impl.ComplianceEvidenceServiceImpl} writes after a write to the
 * evidence register.
 *
 * Bigger picture:
 * Evidence is what an auditor checks, so each create, update, delete and control replace is logged with the item
 * and the organization. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceEvidenceServiceLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceEvidenceServiceLogConstant() {
    }

    // Logged after a new evidence item is saved with its key.
    public static final String EVIDENCE_CREATED = "Evidence created: id={}, organizationId={}, key={}, type={}";

    // Logged after an evidence item is saved with its new fields and controls, with the link counts of the replace.
    public static final String EVIDENCE_UPDATED = "Evidence updated: id={}, organizationId={}, type={}, controls={}, "
            + "added={}, removed={}";

    // Logged after an evidence item is marked deleted.
    public static final String EVIDENCE_DELETED = "Evidence deleted: id={}, organizationId={}";

    // Logged when an admin starts to record an evidence item.
    public static final String EVIDENCE_CREATING = "Creating evidence: userId={}, organizationId={}, type={}";

    // Logged when an admin starts to edit an evidence item.
    public static final String EVIDENCE_UPDATING = "Updating evidence: id={}, userId={}, organizationId={}";

    // Logged when an admin starts to delete an evidence item.
    public static final String EVIDENCE_DELETING = "Deleting evidence: id={}, userId={}, organizationId={}";

    // Logged when the evidence register is asked for.
    public static final String EVIDENCE_LISTING = "Listing evidence: userId={}, organizationId={}";

    // Logged after the evidence register is read, with the number of rows.
    public static final String EVIDENCE_LISTED = "Evidence listed: userId={}, organizationId={}, count={}";

    // Logged when one evidence item is asked for.
    public static final String EVIDENCE_READING = "Reading evidence: id={}, userId={}, organizationId={}";

    // Logged after one evidence item is read.
    public static final String EVIDENCE_READ = "Evidence read: id={}, userId={}, organizationId={}";

    // Logged when the detail of an evidence item is put together.
    public static final String EVIDENCE_DETAIL_BUILDING = "Building evidence detail: id={}, organizationId={}";

    // Logged after the detail of an evidence item is put together, with the number of controls it proves.
    public static final String EVIDENCE_DETAIL_BUILT = "Evidence detail built: id={}, organizationId={}, controls={}";

    // Logged when the attachment checks ask for an evidence item by its ID alone.
    public static final String EVIDENCE_ENTITY_READING = "Reading evidence entity: id={}";

    // Logged after the attachment checks got the evidence item.
    public static final String EVIDENCE_ENTITY_READ = "Evidence entity read: id={}, organizationId={}";

    // Logged when the backup domain asks whether evidence cites a run of a source.
    public static final String BACKUP_SOURCE_USE_CHECKING = "Checking evidence use of backup source: sourceId={}, "
            + "organizationId={}";

    // Logged after the backup source check, with its answer.
    public static final String BACKUP_SOURCE_USE_CHECKED = "Evidence use of backup source checked: sourceId={}, "
            + "organizationId={}, inUse={}";

    // Logged when the drill completion asks whether evidence already cites a ticket.
    public static final String TICKET_EVIDENCE_CHECKING = "Checking ticket evidence: ticketId={}, organizationId={}";

    // Logged after the ticket evidence check, with its answer.
    public static final String TICKET_EVIDENCE_CHECKED = "Ticket evidence checked: ticketId={}, organizationId={}, "
            + "exists={}";

    // Logged when a finished drill ticket starts to record its evidence.
    public static final String DRILL_EVIDENCE_CREATING = "Creating drill evidence: ticketId={}, collectedById={}, "
            + "organizationId={}, controls={}";

    // Logged after the evidence of a finished drill ticket is stored, with its key.
    public static final String DRILL_EVIDENCE_CREATED = "Drill evidence created: id={}, ticketId={}, organizationId={}, "
            + "key={}, validUntil={}";
}
