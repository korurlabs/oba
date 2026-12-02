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
    public static final String HEAD_MOVED =
            "Agent pull request head moved, CI is watched again: pullRequestId={}, number={}, headSha={}";
    public static final String PULL_REQUEST_ENDED =
            "Agent pull request ended: pullRequestId={}, number={}, state={}, ticketId={}";
    public static final String CI_DEFERRED_RUN_OPEN =
            "CI verdict deferred, the ticket has an open run: pullRequestId={}, ticketId={}";
    public static final String CI_VERDICT =
            "Agent pull request CI verdict: pullRequestId={}, number={}, headSha={}, verdict={}";
    public static final String FIX_CAP_REACHED =
            "Pending fix dropped, the pull request used its fix runs: pullRequestId={}, number={}, fixRunsUsed={}";
    public static final String WAIT_ENDED =
            "Build run no longer waits for the ticket of an ended pull request: runId={}, waitingForTicketId={}";
    public static final String RUN_OF_PULL_REQUEST_MISSING =
            "The run that opened an agent pull request is gone, nothing is written in its name: pullRequestId={}, runId={}";
    public static final String PULL_REQUEST_GONE_ON_GITHUB =
            "Agent pull request not found on GitHub, left as it is: pullRequestId={}, repository={}, number={}";
}
