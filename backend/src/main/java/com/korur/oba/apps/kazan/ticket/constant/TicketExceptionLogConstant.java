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
     * Log message for when an agent run's move of an incident to DONE is skipped, because its RCA or lessons
     * learned is blank.
     */
    public static final String TICKET_NOT_DONE_INCIDENT_REVIEW_MISSING =
            "Incident not moved to DONE for an agent run, its RCA or lessons learned is blank: ticketId={}, "
                    + "agentUserId={}";

    /**
     * Log message for when a ticket names a vulnerability that is unknown, deleted or of another organization.
     */
    public static final String TICKET_VULNERABILITY_NOT_FOUND =
            "Ticket vulnerability is no live vulnerability of the organization: vulnerabilityId={}, organizationId={}";

    /**
     * Log message for when a ticket names a risk that is unknown, deleted or of another organization.
     */
    public static final String TICKET_RISK_NOT_FOUND =
            "Ticket risk is no live risk of the organization: riskId={}, organizationId={}";
}
