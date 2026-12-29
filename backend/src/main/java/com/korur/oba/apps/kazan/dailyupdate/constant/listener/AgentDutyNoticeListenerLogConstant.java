package com.korur.oba.apps.kazan.dailyupdate.constant.listener;

/**
 * Log message constants of a notice about an agent's duty run. No message carries the notice's text or its label.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public final class AgentDutyNoticeListenerLogConstant {

    private AgentDutyNoticeListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Start of a notice: the agent that posts it, the duty run and the person it names.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_REQUESTED = "Agent duty notice requested: agent={}, run={}, recipient={}";

    /**
     * End of a notice that was not refused: the agent and the duty run.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     */
    public static final String AGENT_DUTY_NOTICE_HANDLED = "Agent duty notice handled: agent={}, run={}";
}
