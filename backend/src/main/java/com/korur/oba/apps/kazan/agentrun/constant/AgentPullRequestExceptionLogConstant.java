package com.korur.oba.apps.kazan.agentrun.constant;

/**
 * Exception log messages for the pull requests of agent runs.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentPullRequestExceptionLogConstant {

    private AgentPullRequestExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String PULL_REQUEST_NOT_FOUND = "Held run not released or review not sent, the ticket has no "
            + "open pull request of an agent run: ticketId={}, organizationId={}";
    public static final String RUN_NOT_HELD =
            "Held run not released, no run is held on the pull request: pullRequestId={}, ticketId={}";
    public static final String AGENT_NOT_FIREABLE =
            "Held run not released or review not sent, the agent cannot be fired: ticketId={}, agentUserId={}";
    public static final String RUN_HELD_AGAIN =
            "Held run not released, the pull request's new head holds it again: pullRequestId={}, ticketId={}";
    public static final String RUN_HELD_ON_OTHER_HEAD = "Review not sent, the run is held on another head than the "
            + "send named: pullRequestId={}, ticketId={}, heldHeadSha={}, namedHeldHeadSha={}";
    public static final String REVIEW_SENT_MEANWHILE = "Review not sent, a fix run took review comments since they "
            + "were read: ticketId={}, servedBefore={}, servedNow={}";
    public static final String RUN_HELD_DURING_RETRY = "Run not retried, a run was held on the pull request while "
            + "the retry waited: pullRequestId={}, ticketId={}, heldRunKind={}, heldHeadSha={}";
    public static final String GITHUB_NOT_CONFIGURED =
            "Review not sent, GitHub is not connected for the organization: ticketId={}, organizationId={}";
}
