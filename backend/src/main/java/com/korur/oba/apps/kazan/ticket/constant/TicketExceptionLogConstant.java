package com.korur.oba.apps.kazan.ticket.constant;

/**
 * Log message constants for ticket domain exceptions.
 * <p>
 * These constants provide consistent exception logging messages across
 * the ticket domain, used in validators and services when errors occur.
 */
public final class TicketExceptionLogConstant {

    private TicketExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for when a ticket is not found.
     */
    public static final String TICKET_NOT_FOUND = "Ticket not found: {}";

    /**
     * Log message for when a ticket assignee is not found.
     */
    public static final String TICKET_ASSIGNEE_NOT_FOUND = "Ticket assignee not found: ticketId={}, userId={}";

    /**
     * Log message for when a ticket reviewer is not found.
     */
    public static final String TICKET_REVIEWER_NOT_FOUND = "Ticket reviewer not found: ticketId={}, userId={}";

    /**
     * Log message for when a ticket status transition is invalid.
     */
    public static final String TICKET_INVALID_STATUS_TRANSITION = "Invalid ticket status transition: ticketId={}, from={}, to={}";

    /**
     * Log message for when a ticket cannot be moved to a sprint.
     */
    public static final String TICKET_CANNOT_MOVE_TO_SPRINT = "Ticket cannot be moved to sprint: ticketId={}, sprintId={}";

    /**
     * Log message for when a parent ticket reference is invalid.
     */
    public static final String TICKET_INVALID_PARENT = "Invalid parent ticket: ticketId={}, parentTicketId={}";

    /**
     * Log message for when an agent run's move of a backlog ticket to DONE is skipped, because its board runs no
     * ACTIVE sprint.
     */
    public static final String TICKET_NOT_DONE_NO_ACTIVE_SPRINT =
            "Backlog ticket not moved to DONE for an agent run, its board has no ACTIVE sprint: ticketId={}, "
                    + "boardId={}, agentUserId={}";

    /**
     * Log message for when an incident oba found solved stays open in the backlog, because its board runs no ACTIVE
     * sprint to close it in.
     */
    public static final String RESOLVED_INCIDENT_NOT_DONE_NO_ACTIVE_SPRINT =
            "Resolved incident left open in the backlog, its board has no ACTIVE sprint: ticketId={}, boardId={}";

    /**
     * Log message for when an agent run's move of an incident to DONE is skipped, because its RCA or lessons
     * learned is blank.
     */
    public static final String TICKET_NOT_DONE_INCIDENT_REVIEW_MISSING =
            "Incident not moved to DONE for an agent run, its RCA or lessons learned is blank: ticketId={}, "
                    + "agentUserId={}";

    /**
     * Log message for a drill that is not set to DONE because its outcome is not recorded.
     */
    public static final String TICKET_NOT_DONE_DRILL_OUTCOME_MISSING =
            "Drill not moved to DONE, its outcome is not recorded: ticketId={}";

    /**
     * Log message for drill details sent with a type other than DRILL.
     */
    public static final String TICKET_DRILL_NOT_ALLOWED =
            "Drill details sent for a ticket that is no DRILL ticket: type={}";

    /**
     * Log message for a DRILL ticket without its drill type.
     */
    public static final String TICKET_DRILL_REQUIRED = "DRILL ticket without a drill type";

    /**
     * Log message for a drill that misses fields its drill type requires.
     */
    public static final String TICKET_DRILL_FIELDS_REQUIRED = "Drill misses fields its type requires: drillType={}, "
            + "fields={}";

    /**
     * Log message for a drill that sends fields its drill type does not take.
     */
    public static final String TICKET_DRILL_FIELDS_NOT_ALLOWED = "Drill sends fields its type does not take: "
            + "drillType={}, fields={}";

    /**
     * Log message for a drill runbook that is no live runbook of the organization.
     */
    public static final String TICKET_DRILL_RUNBOOK_NOT_FOUND =
            "Drill runbook not found: runbookId={}, organizationId={}";

    /**
     * Log message for a playbook of a drill or an incident that is no live playbook of the organization.
     */
    public static final String TICKET_PLAYBOOK_NOT_FOUND =
            "Ticket playbook not found: playbookId={}, organizationId={}";

    /**
     * Log message for a playbook sent for a ticket that is no INCIDENT ticket.
     */
    public static final String TICKET_PLAYBOOK_NOT_ALLOWED =
            "Playbook sent for a ticket that is no INCIDENT ticket: type={}, playbookId={}";

    /**
     * Purpose:
     * Log message for an update that would turn a DRILL, INCIDENT or EXPIRATION ticket into another type, or another
     * ticket into one.
     *
     * Bigger picture:
     * These kinds keep their own details, which a type change would leave behind or lack.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-21
     */
    public static final String TICKET_KIND_FIXED =
            "Ticket type change into or out of DRILL, INCIDENT or EXPIRATION refused: storedType={}, type={}";

    /**
     * Log message for when a ticket names a control that is unknown, deleted or of another organization.
     */
    public static final String TICKET_CONTROL_NOT_FOUND =
            "Ticket control is no control of the organization: controlId={}, organizationId={}";

    /**
     * Log message for when a ticket names a vulnerability that is unknown, deleted or of another organization.
     */
    public static final String TICKET_VULNERABILITY_NOT_FOUND =
            "Ticket vulnerability is no live vulnerability of the organization: vulnerabilityId={}, organizationId={}";

    /**
     * Log message for a full update based on another version than the stored one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    public static final String TICKET_VERSION_OUTDATED =
            "Ticket {} changed meanwhile: sent version={}, stored version={}";

    /**
     * Log message for an EXPIRATION ticket sent without its expiration details.
     */
    public static final String TICKET_EXPIRATION_REQUIRED = "EXPIRATION ticket without expiration details";

    /**
     * Purpose:
     * Log message for expiration details sent with another type.
     *
     * Bigger picture:
     * Only an EXPIRATION ticket holds expiration details, so the refusal names the type that was sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String TICKET_EXPIRATION_NOT_ALLOWED = "Expiration details refused on a ticket of type {}";

    /**
     * Purpose:
     * Log message for an expiring asset that is no active inventory asset of the organization.
     *
     * Bigger picture:
     * The asset and organization ids show which link was refused without echoing the request body.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String TICKET_EXPIRATION_ASSET_NOT_FOUND =
            "Expiration asset not linkable: assetId={}, organizationId={}";

    /**
     * Purpose:
     * Log message for a reminders read of a ticket that is no EXPIRATION ticket.
     *
     * Bigger picture:
     * Only an EXPIRATION ticket has an expiry to be reminded of, so the refusal names the type that was read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public static final String TICKET_NOT_EXPIRATION = "Ticket has no expiry reminders: ticketId={}, type={}";

    /**
     * Purpose:
     * Log message for a ticket that is not the agent's own free ticket when the agent is put on it.
     *
     * Bigger picture:
     * The caller checks the ticket first, so this line points at a programming error, and the ids say where to look.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String TICKET_NOT_FREE_TICKET_OF_AGENT =
            "Agent not put on a ticket that is not its own, follows an earlier ticket or is or was assigned: "
                    + "ticketId={}, agentUserId={}";

    /**
     * Purpose:
     * Log message for a user to put on a ticket as an agent who is no agent of the organization.
     *
     * Bigger picture:
     * The caller names an agent it runs itself, so this line points at a programming error.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String TICKET_ASSIGNEE_NO_AGENT_OF_ORGANIZATION =
            "User not put on the ticket, it is no agent of the organization: ticketId={}, userId={}";
}
