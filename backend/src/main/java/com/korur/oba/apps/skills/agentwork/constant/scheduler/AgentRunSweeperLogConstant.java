package com.korur.oba.apps.skills.agentwork.constant.scheduler;

/**
 * Log messages of the scheduled sweep of agent runs.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunSweeperLogConstant {

    private AgentRunSweeperLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String ENABLED =
            "Agent run sweep runs every {}; pull requests are read for the organization of the GitHub App only";
    public static final String DISABLED =
            "Agent run sweep is turned off: stalled fires, overdue runs and lost GitHub deliveries are not swept";
    public static final String STEP_FAILED = "Agent run sweep step failed: step={}";
    public static final String SWEPT = "Agent run sweep done: refired or lost={}, timed out={}, cancelled={}, "
            + "approved builds queued={}, agents fired={}, pull requests={}, reviews asked={}";

    // Step names, as the failure log names them.
    public static final String STEP_RECOVER_FIRES = "recoverFires";
    public static final String STEP_END_OVERDUE_RUNS = "endOverdueRuns";
    public static final String STEP_CANCEL_ORPHAN_RUNS = "cancelOrphanRuns";
    public static final String STEP_QUEUE_APPROVED_BUILDS = "queueApprovedBuilds";
    public static final String STEP_FIRE_QUEUED_RUNS = "fireQueuedRuns";
    public static final String STEP_RECONCILE_PULL_REQUESTS = "reconcilePullRequests";
    public static final String STEP_ASK_FOR_MISSING_REVIEWS = "askForMissingReviews";
}
