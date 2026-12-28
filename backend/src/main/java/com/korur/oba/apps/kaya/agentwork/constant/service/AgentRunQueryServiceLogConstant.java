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

    public static final String OLDEST_QUEUED_RUN_FINDING =
            "Finding the oldest queued run an agent may start: agentUserId={}";
    public static final String OLDEST_QUEUED_RUN_FOUND =
            "Oldest queued run an agent may start looked up: agentUserId={}, found={}";
    public static final String LISTING_WAITING_TICKETS = "Listing the agent tickets that wait for people";
    public static final String WAITING_TICKETS_LISTED =
            "Agent tickets that wait for people listed: plansWaiting={}, buildsWaiting={}, runsToRetry={}";
    public static final String PUSH_REFUSED =
            "Push refused to an agent session: organizationId={}, agentUserId={}, repository={}, branch={}, reason={}";
    public static final String PUSH_ALLOWED =
            "Push allowed to an agent session: organizationId={}, agentUserId={}, repository={}, branch={}, reason={}";
}
