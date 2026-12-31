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

    public static final String RUN_OF_ORGANIZATION_FINDING =
            "Finding a run of an organization: runId={}";
    public static final String RUN_OF_ORGANIZATION_FOUND =
            "Run of an organization found: runId={}";
    public static final String RUNNING_DUTY_RUN_LOCKING =
            "Locking a running duty run and its duty: runId={}";
    public static final String RUNNING_DUTY_RUN_LOCKED =
            "Running duty run and its duty locked: runId={}";
    public static final String OLDEST_QUEUED_RUN_FINDING =
            "Finding the oldest queued run an agent may start: agentUserId={}";
    public static final String OLDEST_QUEUED_RUN_FOUND =
            "Oldest queued run an agent may start looked up: agentUserId={}, found={}";
    public static final String BRIEF_OF_DUTY_RUN_BUILDING =
            "Building the brief of a duty run: runId={}, dutyId={}";
    public static final String BRIEF_OF_DUTY_RUN_BUILT =
            "Brief of a duty run built: runId={}, dutyId={}";
    public static final String APPROVED_PLAN_OF_BRIEF_ADDING =
            "Adding the approved plan to the brief of a run: runId={}, planId={}";
    public static final String APPROVED_PLAN_OF_BRIEF_ADDED =
            "Approved plan added to the brief of a run: runId={}, planId={}";
    public static final String LISTING_WAITING_TICKETS = "Listing the agent tickets that wait for people";
    public static final String WAITING_TICKETS_LISTED =
            "Agent tickets that wait for people listed: plansWaiting={}, buildsWaiting={}, runsToRetry={}";
    public static final String PUSH_REFUSED =
            "Push refused to an agent session: organizationId={}, agentUserId={}, repository={}, branch={}, reason={}";
    public static final String PUSH_ALLOWED =
            "Push allowed to an agent session: organizationId={}, agentUserId={}, repository={}, branch={}, reason={}";
}
