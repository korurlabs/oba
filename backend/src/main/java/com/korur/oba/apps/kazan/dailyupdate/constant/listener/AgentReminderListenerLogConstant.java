package com.korur.oba.apps.kazan.dailyupdate.constant.listener;

/**
 * Log message constants of an agent's morning reminder of its tickets that wait for people. No message carries
 * the reminder's text. Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentReminderListenerLogConstant {

    private AgentReminderListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_REMINDER_REQUESTED = "Agent reminder requested: agent={}, tickets={}";
    public static final String AGENT_REMINDER_HANDLED = "Agent reminder handled: agent={}";
    public static final String AGENT_REMINDER_SKIPPED_AGENT_MAY_NOT_POST = "Agent reminder not posted, the agent may no longer write in Kazan: agent={}";
    public static final String AGENT_REMINDER_SKIPPED_GONE = "Agent reminder not posted, the agent, its membership, the organization or the entry of the agent's card or root of today is gone, or the agent cannot read the Updates channel: agent={}";
}
