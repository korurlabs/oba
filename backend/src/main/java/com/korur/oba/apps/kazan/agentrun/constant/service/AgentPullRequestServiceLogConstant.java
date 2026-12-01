package com.korur.oba.apps.kazan.agentrun.constant.service;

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
    public static final String COUNTING_EVENT_RECORDED =
            "Agent pull request review recorded: pullRequestId={}, number={}, at={}";
    public static final String CI_DEFERRED_RUN_OPEN =
            "CI verdict deferred, the ticket has an open run: pullRequestId={}, ticketId={}";
    public static final String CI_VERDICT =
            "Agent pull request CI verdict: pullRequestId={}, number={}, headSha={}, verdict={}, ciRoundsUsed={}";
    public static final String RUN_HELD =
            "Agent run held: pullRequestId={}, number={}, kind={}, unreadable={}, paths={}";
    public static final String RUN_QUEUED =
            "Agent run queued for a pull request: pullRequestId={}, ticketId={}, runId={}, kind={}";
    public static final String RUN_NOT_QUEUED_NOT_FIREABLE =
            "Agent run not queued, the agent cannot be fired: pullRequestId={}, ticketId={}, agentUserId={}, kind={}";
    public static final String RUN_NOT_QUEUED_TICKET_CLOSED =
            "Agent run not queued, the ticket is gone or DONE: pullRequestId={}, ticketId={}, kind={}";
    public static final String FIX_CAP_REACHED =
            "Pending fix dropped, the pull request used its fix runs: pullRequestId={}, number={}, fixRunsUsed={}";
    public static final String FILES_UNREADABLE =
            "Changed files of an agent pull request could not be read, the run is held: repository={}, number={}";
    public static final String HELD_RUN_RELEASED =
            "Held agent run released by a person: pullRequestId={}, ticketId={}, kind={}, userId={}, runId={}";
    public static final String WAIT_ENDED =
            "Build run no longer waits for the ticket of an ended pull request: runId={}, waitingForTicketId={}";
    public static final String RUN_OF_PULL_REQUEST_MISSING =
            "The run that opened an agent pull request is gone, nothing is written in its name: pullRequestId={}, runId={}";
    public static final String PULL_REQUEST_GONE_ON_GITHUB =
            "Agent pull request not found on GitHub, left as it is: pullRequestId={}, repository={}, number={}";
    public static final String HEAD_UNREADABLE =
            "Head of an agent pull request could not be read on GitHub, the fix run is held: repository={}, number={}";
    public static final String HEAD_MOVED_DURING_READ =
            "Head of an agent pull request moved while its changed files were read, the fix run is held: repository={}, number={}, headBefore={}, headAfter={}";
    public static final String FILES_OF_ANOTHER_COMMIT =
            "Changed files of an agent pull request were not all read on its head, the fix run is held: repository={}, number={}, headSha={}, filename={}, fileCommitSha={}";
    public static final String FILES_PAGE_WITHOUT_HEAD =
            "A page of the changed files of an agent pull request names no change on its head, the fix run is held: repository={}, number={}, headSha={}, page={}";
    public static final String FILES_COUNT_DIFFERS =
            "Changed files of an agent pull request differ in number from GitHub's count on its head, the fix run is held: repository={}, number={}, headSha={}, filesRead={}, changedFiles={}";
    public static final String HEAD_CLASSIFIED_BEFORE_FIRE =
            "Head of an agent pull request moved before a fix run fired, its files are clean: runId={}, pullRequestId={}, queuedOnHead={}, headSha={}";
    public static final String RUN_HELD_BEFORE_FIRE =
            "Fix run held instead of fired, the head of its pull request moved: runId={}, pullRequestId={}, headSha={}";
    public static final String RUN_ENDED_PULL_REQUEST_ENDED =
            "Fix run ended instead of fired, its pull request is no longer open: runId={}, ticketId={}, headSha={}";
    public static final String PENDING_FIX_FAILED =
            "Pending fix run could not be queued: pullRequestId={}";
    public static final String REVIEW_SENT = "Review sent to agent, a FIX run is queued: pullRequestId={}, ticketId={}, "
            + "runId={}, comments={}, sentByUserId={}";
    public static final String REVIEW_PENDING = "Review sent to agent while a run is open, it waits on the pull "
            + "request: pullRequestId={}, ticketId={}, comments={}, sentByUserId={}";
}
