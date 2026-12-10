package com.korur.oba.apps.kazan.dailyupdate.constant.listener;

/**
 * Log message constants of the phases an agent's work on a ticket reaches, which its daily update card shows.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentTicketPhaseListenerLogConstant {

    private AgentTicketPhaseListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_PHASE_CHANGED = "Agent ticket phase changed: ticket={}, agent={}, phase={}";
    public static final String AGENT_PHASE_HANDLED = "Agent ticket phase handled: ticket={}, agent={}, phase={}";
}
