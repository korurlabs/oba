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
    public static final String AGENT_PHASE_SKIPPED_AGENT_MAY_NOT_POST = "Agent card line not written, the agent may no longer write in Kazan: ticket={}, agent={}, phase={}";
    public static final String AGENT_PHASE_SKIPPED_GONE = "Agent card line not written, the agent, its membership, the organization or the card is gone, or the agent cannot read the Updates channel: ticket={}, agent={}, phase={}";
}
