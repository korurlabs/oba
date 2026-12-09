package com.korur.oba.apps.kazan.dailyupdate.constant.listener;

/**
 * Log message constants of the notices an agent posts about its ticket. No message carries the notice's text.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTicketNoticeListenerLogConstant {

    private AgentTicketNoticeListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_NOTICE_REQUESTED = "Agent notice requested: ticket={}, agent={}, recipients={}";
    public static final String AGENT_NOTICE_HANDLED = "Agent notice handled: ticket={}, agent={}";
    public static final String AGENT_NOTICE_SKIPPED_AGENT_MAY_NOT_POST = "Agent notice not posted, the agent may no longer write in Kazan: ticket={}, agent={}";
    public static final String AGENT_NOTICE_SKIPPED_GONE = "Agent notice not posted, the agent, its membership, the organization, the ticket or the entry of the agent's card or root of today is gone, or the agent cannot read the Updates channel: ticket={}, agent={}";
}
