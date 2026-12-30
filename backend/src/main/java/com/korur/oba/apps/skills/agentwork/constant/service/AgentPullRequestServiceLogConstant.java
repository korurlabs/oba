package com.korur.oba.apps.skills.agentwork.constant.service;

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
    public static final String PULL_REQUEST_CLOSING =
            "Closing an agent pull request GitHub reports closed: repository={}, number={}, merged={}, baseRef={}, "
                    + "defaultBranch={}, delivery={}";
    public static final String PULL_REQUEST_CLOSED =
            "Agent pull request close handled: pullRequestId={}, repository={}, number={}, merged={}, closedNow={}";
    public static final String PULL_REQUEST_ENDED =
            "Agent pull request ended: pullRequestId={}, number={}, state={}, ticketId={}, closedNow={}";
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
    public static final String PULL_REQUEST_GONE_ON_GITHUB =
            "Agent pull request not found on GitHub, left as it is: pullRequestId={}, repository={}, number={}";
    public static final String RECONCILE_SKIPPED_NOT_FOUND =
            "Agent pull request not read on GitHub, Skills has no such row: pullRequestId={}";
    public static final String RECONCILE_SKIPPED_NOT_OPEN =
            "Agent pull request not read on GitHub, it is no longer open in Skills: pullRequestId={}, number={}, "
                    + "state={}";
    public static final String RECONCILE_SKIPPED_GITHUB_NOT_ENABLED =
            "Agent pull request not read on GitHub, the integration is not enabled for its organization: "
                    + "pullRequestId={}, number={}, organizationId={}";
    public static final String AGENT_CONFIGURATION_CHECK_DROPPED =
            "Agent configuration check of a head dropped, the pull request is no longer open or its head moved "
                    + "while GitHub was read: pullRequestId={}, number={}, headSha={}";
    public static final String FOLDER_LIMIT_APPLYING =
            "Applying the review folder: repository={}, number={}, headSha={}, reviewWanted={}";
    public static final String FOLDER_LIMIT_APPLIED =
            "Applied the review folder: repository={}, number={}, headSha={}, state={}, reported={}";
    public static final String FOLDER_HEAD_NOT_CURRENT =
            "Pull request ended, or its head or base changed since: repository={}, number={}, headSha={}, state={}";
    public static final String FOLDER_NOT_APPLIED =
            "Pull request not read for the review folder: repository={}, number={}, headSha={}, state={}";
    public static final String AUTO_MERGE_UNREAD =
            "Automatic merge not read, it counts as on: repository={}, number={}, headSha={}, state={}";
    public static final String AUTO_MERGE_LEFT_ON =
            "Automatic merge may still be on: repository={}, number={}, headSha={}, state={}";
    public static final String FOLDER_REFUSAL_REPORTED =
            "Head does not fit the review folder, reported once: repository={}, number={}, headSha={}, state={}";
    public static final String BEHIND_POST_FAILED =
            "Behind check run not posted: repository={}, number={}, headSha={}, state={}";
    public static final String CODE_QUALITY_WARNING_REPORTING =
            "Reporting an open code quality warning: pullRequestId={}, number={}, headSha={}";
    public static final String CODE_QUALITY_WARNING_REPORTED =
            "Open code quality warning on a head, reported once: pullRequestId={}, number={}, headSha={}";
    public static final String CODE_QUALITY_CHECK_RUN_NOT_CONFIGURED =
            "Code quality check run not posted, the approvals App is not configured: pullRequestId={}, headSha={}";
    public static final String CODE_QUALITY_WARNING_HANDLED =
            "Open code quality warning handled: pullRequestId={}, headSha={}, reported={}";
    public static final String MERGE_RETRY_ADVANCING = "Advancing the merge retry: pullRequestId={}, headSha={}";
    public static final String MERGE_RETRY_ADVANCED = "Advanced the merge retry: pullRequestId={}, headSha={}, step={}";
    public static final String MERGE_RETRY_CLOSING = "Closing a merge attempt: pullRequestId={}, headSha={}";
    public static final String MERGE_RETRY_CLOSED = "Closed a merge attempt: pullRequestId={}, headSha={}, closed={}";
    public static final String MERGE_LEAVING = "Leaving a merge to a person: pullRequestId={}, headSha={}";
    public static final String MERGE_LEAVING_HANDLED = "Merge handover done: pullRequestId={}, headSha={}, leftNow={}";
    public static final String MERGE_LEFT_TO_PERSON = "Merge left to a person: pullRequestId={}, headSha={}, reason={}";
}
