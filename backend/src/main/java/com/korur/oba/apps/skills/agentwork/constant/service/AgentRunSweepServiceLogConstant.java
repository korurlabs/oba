package com.korur.oba.apps.skills.agentwork.constant.service;

/**
 * Log messages of the sweep that keeps agent runs from hanging.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunSweepServiceLogConstant {

    private AgentRunSweepServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RUN_REFIRED =
            "Agent run fired again, no session started it: runId={}, ticketId={}, fireStatus={}, fireCount={}";
    public static final String RUN_FIRE_LOST =
            "Agent run failed, its fires started no session: runId={}, ticketId={}, fireCount={}";
    public static final String RUN_TIMED_OUT =
            "Agent run timed out, its deadline passed: runId={}, ticketId={}, kind={}, deadlineAt={}";
    public static final String RUN_ORPHAN_CANCELLED =
            "Open agent run cancelled, its ticket is gone, DONE or no longer assigned to its agent: runId={}, ticketId={}, reason={}";
    public static final String RUN_FAILED =
            "Agent run sweep failed for a run: runId={}";
    public static final String AGENT_FAILED =
            "Agent run sweep failed to fire the queued runs of an agent: organizationId={}, agentUserId={}";
    public static final String PULL_REQUEST_FAILED =
            "Agent run sweep failed for a pull request: pullRequestId={}";
    public static final String APPROVED_BUILD_FAILED =
            "Agent run sweep failed to queue the build of an approved plan: planId={}, ticketId={}";

    public static final String WAIT_RELEASED =
            "Agent run wait ended, the ticket it waited for builds no more: runId={}, waitingForTicketId={}";
    public static final String WAIT_RELEASE_FAILED = "Agent run wait release raised an error: runId={}";
    public static final String REVIEW_ASK_FAILED =
            "Agent run sweep failed to ask for the review of a pull request: pullRequestId={}";
    public static final String REVIEW_ASKS_STARTED =
            "Agent run sweep asks for the reviews agent pull requests still wait for";
    public static final String REVIEW_ASKS_DONE =
            "Agent run sweep asked for missing reviews: openPullRequests={}, asked={}";
}
