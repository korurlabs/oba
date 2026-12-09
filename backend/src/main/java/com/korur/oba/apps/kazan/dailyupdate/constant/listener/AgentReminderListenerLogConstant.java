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
}
