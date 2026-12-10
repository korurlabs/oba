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
}
