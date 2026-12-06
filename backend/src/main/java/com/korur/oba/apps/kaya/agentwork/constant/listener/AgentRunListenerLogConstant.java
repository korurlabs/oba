package com.korur.oba.apps.kaya.agentwork.constant.listener;

/**
 * Log messages of the agent run listeners.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunListenerLogConstant {

    private AgentRunListenerLogConstant() {
    }

    public static final String FIRE_FAILED =
            "Agent run fire raised an error: organizationId={}, agentUserId={}, runId={}";
    public static final String FIRE_ROUND_FAILED =
            "Agent run fire round raised an error: organizationId={}, agentUserId={}";
    public static final String DECISION_FAILED =
            "Agent plan decision follow-up raised an error: organizationId={}, planId={}";
    public static final String SESSION_TICKET_LINK_FAILED =
            "Agent run ticket link on an updated session raised an error: organizationId={}, sessionId={}";
}
