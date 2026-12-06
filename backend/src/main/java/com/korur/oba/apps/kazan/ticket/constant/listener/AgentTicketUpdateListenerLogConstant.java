package com.korur.oba.apps.kazan.ticket.constant.listener;

/**
 * Log messages of the moves and comments agent work asks for on an agent's ticket.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTicketUpdateListenerLogConstant {

    private AgentTicketUpdateListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMMENT_SKIPPED_TICKET_GONE =
            "Agent comment not written, the ticket is gone: ticketId={}, agentUserId={}";
    public static final String COMMENT_SKIPPED_AGENT_GONE =
            "Agent comment not written, the agent is gone from the organization: ticketId={}, agentUserId={}";
}
