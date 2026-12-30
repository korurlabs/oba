package com.korur.oba.apps.skills.agentwork.constant.scheduler;

/**
 * Log messages of the morning reminder of the agent tickets that wait for people.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentReminderSchedulerLogConstant {

    private AgentReminderSchedulerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUN_COMPLETED =
            "Agent reminders: {} waiting tickets of {} agents, {} reminders asked for, {} failed";
    public static final String TICKETS_NOT_READ =
            "Agent reminders: the waiting tickets were not read; the next workday's run reads them again";
    public static final String AGENT_FAILED =
            "Agent reminder for agent {} of organization {} not asked for; the next workday's run tries again";
}
