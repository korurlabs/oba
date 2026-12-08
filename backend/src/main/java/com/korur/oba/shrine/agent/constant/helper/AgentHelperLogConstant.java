package com.korur.oba.shrine.agent.constant.helper;

/**
 * Log messages of the agent helper when it asks for a direct message from an agent about a ticket.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentHelperLogConstant {

    private AgentHelperLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TICKET_NOTICE_REQUESTING =
            "Asking for a message from the agent about a ticket: ticketId={}, agentUserId={}";
    public static final String TICKET_NOTICE_REQUESTED =
            "Message from the agent about a ticket asked for: ticketId={}, agentUserId={}, recipients={}";
}
