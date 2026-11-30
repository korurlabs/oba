package com.korur.oba.shrine.agent.constant.validator;

/**
 * Log messages of the agent refusals. They carry ids and the refused action only, never an agent name.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentValidatorLogConstant {

    private AgentValidatorLogConstant() {
    }

    public static final String AGENT_CALLER_REFUSED =
            "Agent caller refused: agentId={}, action={}";
    public static final String AGENT_CALLER_NAMING_AGENT_REFUSED =
            "Agent caller naming an agent refused: agentId={}, targetAgentId={}, action={}";
    public static final String AGENT_TARGET_REFUSED =
            "Agent target refused: agentId={}, action={}";
    public static final String AGENT_NAME_TAKEN =
            "Agent name taken: organizationId={}, agentId={}";
    public static final String AGENT_OWNER_MISSING =
            "Agent owner missing: organizationId={}, flow={}";
    public static final String AGENT_OWNER_REFUSED =
            "Agent owner refused, not an active person of the organization: organizationId={}, ownerUserId={}";
}
