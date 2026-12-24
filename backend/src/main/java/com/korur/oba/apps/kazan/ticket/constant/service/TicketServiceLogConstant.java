package com.korur.oba.apps.kazan.ticket.constant.service;

/**
 * Purpose:
 * Log message constants for ticket service operations.
 *
 * Bigger picture:
 * These constants provide consistent logging at the service layer,
 * tracking business logic operations and their outcomes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
public final class TicketServiceLogConstant {

    private TicketServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TICKET_CREATED = "Ticket created: {}";
    public static final String TICKET_UPDATED = "Ticket updated: {}";
    public static final String TICKET_UPDATING = "Updating ticket {} from version {}";
    public static final String TICKET_STATUS_UPDATING = "Changing the status of ticket {} to {}";
    public static final String TICKET_STATUS_UPDATED = "Changed the status of ticket {} from {} to {}";
    public static final String TICKET_MENTIONS_SYNCING = "Syncing the description mentions of updated ticket {}";
    public static final String TICKET_MENTIONS_SYNC_HANDLED = "Description mentions of updated ticket {} handled: synced={}";
    public static final String TICKET_DELETED = "Ticket deleted: {}";
    public static final String TICKET_MOVING_FOR_AGENT_RUN =
            "Moving a ticket for an agent run: ticketId={}, agentUserId={}, from={}, to={}";
    public static final String TICKET_MOVED_FOR_AGENT_RUN =
            "Ticket move for an agent run handled: ticketId={}, agentUserId={}, to={}, moved={}";
    public static final String RESOLVED_INCIDENT_CLOSING = "Closing a resolved incident: ticketId={}";
    public static final String RESOLVED_INCIDENT_CLOSED = "Resolved incident handled: ticketId={}, closed={}";
    public static final String RESOLVED_INCIDENT_STEP_STARTING = "Starting a resolved incident step: step={}";
    public static final String RESOLVED_INCIDENT_STEP_FINISHED = "Finished a resolved incident step: step={}";
    public static final String RESOLVED_INCIDENT_LEFT_IN_BACKLOG =
            "Resolved incident left open in the backlog, its board has no ACTIVE sprint: ticketId={}, boardId={}";
    public static final String TICKETS_DELETED = "{} tickets deleted";
    public static final String TICKET_MOVED = "Ticket moved: {} -> {}";
    public static final String TICKET_ASSIGNEES_UPDATED = "Ticket assignees updated: {}";
    public static final String TICKET_REVIEWERS_UPDATED = "Ticket reviewers updated: {}";
    public static final String TICKETS_MOVED_TO_BACKLOG = "Moved {} incomplete tickets from sprint {} to backlog";
    public static final String TICKET_CREATED_FROM_SUGGESTION = "Ticket created from AI suggestion: {}";
    public static final String TICKET_ASSIGNEE_ADDED = "Assignee added to ticket {}: user {}";
    public static final String TICKETS_TRANSFERRED_TO_SPRINT = "Transferred {} tickets to sprint {}";
    public static final String TICKETS_TRANSFERRED_TO_BACKLOG = "Transferred {} tickets to backlog {}";
    public static final String TICKET_RESTORED = "Ticket restored: {}";
    public static final String TICKET_CHILDREN_RESTORED = "Restored children for ticket {}: {} comments, {} assignees, {} reviewers, {} labels";
    public static final String TICKET_SUB_TICKETS_RESTORED = "Restored {} sub-tickets for ticket {}";
    public static final String TICKET_ASSIGNEE_RESTORED = "Restored soft-deleted assignee for ticket {}: user {}";
    public static final String TICKETS_RELOCATED = "Relocated {} tickets via action {}. SourceContextId: {}";
    public static final String TICKETS_BULK_MOVED = "Bulk-moved {} tickets from board {}";
    public static final String TICKET_DETACHED_ON_BOARD_CHANGE = "Sub-ticket {} detached from {} and kept on its board because the parent moves to board {}";
    public static final String TICKET_KEPT_ON_BOARD_ON_RELOCATION = "Sub-ticket {} moved to the backlog of its own board instead of board {} because its parent {} stays";
    public static final String TICKET_STATUS_RESET_FOR_BACKLOG_PLACEMENT = "Ticket {} status auto-reset from {} to {} because it is placed in the backlog";
    public static final String TICKET_TYPE_CONVERTED_FROM_DEPRECATED_ALIAS = "Ticket {} type converted from deprecated {} to {}";
    public static final String TICKET_PERCENTAGE_SYNCED = "Ticket {} percentage set to {} from a daily update";
    public static final String INCIDENT_TICKET_CREATED = "Incident ticket {} created on board {} by system actor {}, playbook {}";
    public static final String INCIDENT_OPENED_PUBLISHED = "Urgent incident {} on board {} at priority {} published for the board members' alert";
    public static final String INCIDENT_TICKET_ALREADY_OPEN = "Incident on board {} already has open ticket {}, nothing written";
    public static final String TICKET_DETAIL_BUILDING = "Building detail of ticket {}";
    public static final String TICKET_DETAIL_BUILT = "Detail of ticket {} built";
    public static final String OPEN_DRILL_TICKETS_FINDING = "Finding open drill tickets of a runbook: organizationId={}, runbookId={}";
    public static final String OPEN_DRILL_TICKETS_FOUND = "Open drill tickets of a runbook found: organizationId={}, runbookId={}, count={}";
    public static final String OPEN_PLAYBOOK_TICKETS_FINDING = "Finding open tickets of a playbook: organizationId={}, playbookId={}";
    public static final String OPEN_PLAYBOOK_TICKETS_FOUND = "Open tickets of a playbook found: organizationId={}, playbookId={}, count={}";
    public static final String OPEN_INCIDENT_TICKETS_FINDING = "Finding open incident tickets by key: organizationId={}, keys={}";
    public static final String OPEN_INCIDENT_TICKETS_FOUND = "Open incident tickets by key found: organizationId={}, count={}";
    public static final String DRILL_SUCCESSOR_CHECKING = "Checking for a live next drill ticket: previousTicketId={}";
    public static final String DRILL_SUCCESSOR_CHECKED = "Live next drill ticket checked: previousTicketId={}, exists={}";
    public static final String ACCESSIBLE_TICKETS_SEARCHING = "Searching accessible tickets: userId={}, organizationId={}, amount={}";
    public static final String ACCESSIBLE_TICKETS_SEARCHED = "Accessible tickets searched: userId={}, organizationId={}, count={}";
    public static final String TICKETS_IN_ORGANIZATION_FINDING = "Finding tickets in an organization: organizationId={}, requested={}";
    public static final String TICKETS_IN_ORGANIZATION_FOUND = "Tickets in an organization found: organizationId={}, count={}";
}
