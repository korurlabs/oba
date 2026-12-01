package com.korur.oba.apps.kazan.agentrun.constant.listener;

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
}
