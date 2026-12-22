package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages the evidence validator writes before it refuses an evidence lookup, its source, its
 * validity or its controls.
 *
 * Bigger picture:
 * Each refusal is logged with the IDs it concerns, so a 404 or 422 on the evidence register can be traced to the
 * request. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceExceptionLogConstant {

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
    private ComplianceEvidenceExceptionLogConstant() {
    }

    // Logged when the organization has no evidence item with the requested ID.
    public static final String EVIDENCE_NOT_FOUND = "Evidence not found: evidenceId={}, organizationId={}";

    // Logged when no organization has the evidence item an attachment access check reads.
    public static final String EVIDENCE_NOT_FOUND_BY_ID = "Evidence not found: evidenceId={}";

    // Logged when the source IDs of a request do not match its evidence type.
    public static final String EVIDENCE_SOURCE_MISMATCH = "Evidence source does not match the type: type={}, "
            + "pullRequestId={}, ticketId={}, backupRunId={}";

    // Logged when the named source is not a live source of the organization.
    public static final String EVIDENCE_SOURCE_NOT_FOUND = "Evidence source not found: type={}, sourceId={}, "
            + "organizationId={}";

    // Logged when drill evidence names a ticket that is no live DRILL ticket the user can see in the organization.
    public static final String EVIDENCE_DRILL_TICKET_INVALID = "Evidence drill ticket invalid: ticketId={}, "
            + "ticketType={}, organizationId={}";

    // Logged when ticket evidence names a drill ticket, which only drill evidence may cite.
    public static final String EVIDENCE_TICKET_IS_DRILL = "Ticket evidence cites a drill ticket: ticketId={}, "
            + "organizationId={}";

    // Logged when drill evidence leaves out the control its drill ticket exercises.
    public static final String EVIDENCE_DRILL_CONTROL_MISSING = "Drill evidence misses the control of its drill "
            + "ticket: ticketId={}, controlId={}, controlIds={}";

    // Logged when the validity end lies before the collection date.
    public static final String EVIDENCE_VALIDITY_INVALID = "Evidence valid until before collected at: collectedAt={}, "
            + "validUntil={}";

    // Logged when some linked control IDs are no control of the organization.
    public static final String EVIDENCE_CONTROLS_NOT_FOUND = "Controls not found: controlIds={}, organizationId={}";

    // Logged when a write names another version than the stored one, so the newer change is kept.
    // Logged when a member tries to edit evidence Kazan recorded from a device check.
    public static final String EVIDENCE_RECORDED_BY_KAZAN =
            "Refused a change of evidence item {} in organization {}: Kazan recorded it from a device check";

    public static final String VERSION_OUTDATED = "Refused a change of evidence item {} in organization {}: version {} "
            + "sent, {} stored";

    // Logged when evidence names a backup run that did not complete, so it proves no backup.
    public static final String EVIDENCE_BACKUP_RUN_NOT_COMPLETED = "Evidence backup run not completed: runId={}, "
            + "status={}, organizationId={}";
}
