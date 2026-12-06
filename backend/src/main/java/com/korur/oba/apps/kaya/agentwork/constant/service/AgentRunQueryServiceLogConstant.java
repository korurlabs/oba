package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the agent run reads.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunQueryServiceLogConstant {

    private AgentRunQueryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PUSH_REFUSED =
            "Push refused to an agent session: organizationId={}, agentUserId={}, repository={}, branch={}, reason={}";
    public static final String PUSH_ALLOWED =
            "Push allowed to an agent session: organizationId={}, agentUserId={}, repository={}, branch={}, reason={}";
}
