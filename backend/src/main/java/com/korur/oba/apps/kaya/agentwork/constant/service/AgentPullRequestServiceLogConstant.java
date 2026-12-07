package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the loop on the pull requests agent runs opened.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentPullRequestServiceLogConstant {

    private AgentPullRequestServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DELIVERY_ALREADY_APPLIED =
            "Pull request delivery applied before, nothing changes: pullRequestId={}, delivery={}, event={}";
    public static final String PUSH_OUT_OF_ORDER =
            "Head move not on the recorded head, left to the next sweep: pullRequestId={}, delivery={}, before={}, "
                    + "headSha={}, recordedHeadSha={}";
    public static final String HEAD_MOVED =
            "Agent pull request head moved, CI is watched again: pullRequestId={}, number={}, headSha={}";
    public static final String PULL_REQUEST_ENDED =
            "Agent pull request ended: pullRequestId={}, number={}, state={}, ticketId={}";
    public static final String MERGED_OUTSIDE_DEFAULT_BRANCH =
            "Agent pull request merged outside the default branch, the ticket is not moved to DONE and the shares "
                    + "stay as they are: pullRequestId={}, number={}, baseRef={}, defaultBranch={}, ticketId={}";
    public static final String TICKET_NOT_DONE_AGENT_UNASSIGNED =
            "Agent pull request merged after the agent was unassigned, the ticket keeps its status: "
                    + "pullRequestId={}, number={}, ticketId={}, agentUserId={}";
    public static final String CI_DEFERRED_RUN_OPEN =
            "CI verdict deferred, the ticket has an open run: pullRequestId={}, ticketId={}";
    public static final String CI_VERDICT =
            "Agent pull request CI verdict: pullRequestId={}, number={}, headSha={}, verdict={}";
    public static final String FIX_CAP_REACHED =
            "Agent pull request reached its push cap, the ticket goes back to TODO: pullRequestId={}, number={}, "
                    + "pushes={}";
    public static final String FIX_CAP_EXCEEDED =
            "Agent pull request pushed past its push cap: pullRequestId={}, number={}, pushes={}, maxPushes={}, "
                    + "ticketId={}";
    public static final String MERGE_CONFLICT_REPORTED =
            "Agent pull request has merge conflicts on its head, reported once: pullRequestId={}, number={}, headSha={}";
    public static final String CONFLICT_CHECK_RUN_NOT_CONFIGURED =
            "Merge conflict check run not posted, the approvals App is not configured: pullRequestId={}, headSha={}";
    public static final String AGENT_CONFIGURATION_FOUND =
            "Agent pull request changes agent configuration on its head, the agent's pushes are refused: "
                    + "pullRequestId={}, number={}, headSha={}, complete={}, paths={}";
    public static final String AGENT_CONFIGURATION_CHECK_RUN_NOT_CONFIGURED =
            "Agent configuration check run not posted, the approvals App is not configured: pullRequestId={}, "
                    + "headSha={}";
    public static final String UNCHECKED_PUSH =
            "Agent pull request head moved without a push allowance since the move before it: pullRequestId={}, "
                    + "number={}, headSha={}, previousMoveAt={}, pushAllowedAt={}";
    public static final String PUSH_CHECK_RUN_NOT_CONFIGURED =
            "Push check run not posted, the approvals App is not configured: pullRequestId={}, headSha={}";
    public static final String HEAD_NOT_CHECKED =
            "Agent pull request head could not be checked on GitHub, the agent's pushes are refused until a sweep "
                    + "checks it: pullRequestId={}, number={}, repository={}, headSha={}";
    public static final String HEAD_NOT_NEWER =
            "GitHub's head is not newer than the recorded one, the sweep leaves the head: pullRequestId={}, "
                    + "number={}, recordedHeadSha={}, headSha={}, status={}";
    public static final String WAIT_ENDED =
            "Build run no longer waits for the ticket of an ended pull request: runId={}, waitingForTicketId={}";
    public static final String RUN_OF_PULL_REQUEST_MISSING =
            "The run that opened an agent pull request is gone, nothing is written in its name: pullRequestId={}, runId={}";
    public static final String PULL_REQUEST_GONE_ON_GITHUB =
            "Agent pull request not found on GitHub, left as it is: pullRequestId={}, repository={}, number={}";
}
