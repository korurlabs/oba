package com.korur.oba.apps.kazan.agentrun.constant.helper;

/**
 * Log messages of the reports agent runs write on their tickets.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunTicketReporterLogConstant {

    private AgentRunTicketReporterLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String COMMENT_SKIPPED_TICKET_GONE =
            "Agent comment not written, the ticket is gone: ticketId={}, agentUserId={}";
    public static final String COMMENT_SKIPPED_AGENT_GONE =
            "Agent comment not written, the agent is gone from the organization: ticketId={}, agentUserId={}";
}
