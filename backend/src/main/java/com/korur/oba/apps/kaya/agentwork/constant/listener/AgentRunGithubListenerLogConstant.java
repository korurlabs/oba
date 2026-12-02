package com.korur.oba.apps.kaya.agentwork.constant.listener;

/**
 * Log messages of the listener that applies GitHub deliveries to the pull requests of agent runs.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunGithubListenerLogConstant {

    private AgentRunGithubListenerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PENDING_FIXES_FAILED =
            "Pending fix runs could not be queued after a run change: organizationId={}, agentUserId={}";
}
