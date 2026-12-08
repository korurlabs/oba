package com.korur.oba.apps.kazan.ticket.constant.listener;

/**
 * Log message constants of the direct messages an agent sends about its ticket. No message carries the
 * notice's text, which may hold a comment's content.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTicketNoticeListenerLogConstant {

    private AgentTicketNoticeListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_NOTICE_SENDING = "Agent notice requested: ticket={}, agent={}, recipients={}";
    public static final String AGENT_NOTICE_SENT = "Agent notice sent: ticket={}, agent={}, sent={}, requested={}";
    public static final String AGENT_NOTICE_SKIPPED_AGENT_MAY_NOT_WRITE = "Agent notice not sent, the agent may no longer write in Kazan: ticket={}, agent={}";
    public static final String AGENT_NOTICE_SKIPPED_GONE = "Agent notice not sent, the agent, its membership, the organization or the ticket is gone: ticket={}, agent={}";
    public static final String AGENT_NOTICE_RECIPIENT_SKIPPED = "Agent notice not sent to a recipient who may not get a direct message: ticket={}, agent={}, recipient={}";
    public static final String AGENT_NOTICE_RECIPIENT_CONVERSATION_GONE = "Agent notice not sent to a recipient whose direct conversation with the agent is gone or unreadable: ticket={}, agent={}, recipient={}";
}
