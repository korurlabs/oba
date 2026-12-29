package com.korur.oba.apps.kazan.ticket.constant.helper;

/**
 * Purpose:
 * Log messages of the write that puts an agent on its own ticket. Arguments are ticket and agent ids and yes or no
 * answers only, never a ticket's key or title or an agent's name.
 *
 * Bigger picture:
 * They tell which agent was put on which ticket without a person asking for it.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public final class KazanAgentTicketAssignerLogConstant {

    private KazanAgentTicketAssignerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DUTY_START_ASSIGNING = "Assigning ticket {} to agent {} for the start by a duty";
    public static final String DUTY_START_ASSIGNED = "Assigned ticket {} to agent {} for the start by a duty";

    public static final String LOCKED_TICKET_FINDING = "Finding locked ticket {}";
    public static final String LOCKED_TICKET_FOUND = "Found locked ticket {}: found={}";

    public static final String AGENT_ASSIGNED_TO_OWN_TICKET = "Ticket {} assigned to agent {}, which made it";
}
