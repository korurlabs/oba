package com.korur.oba.apps.kazan.agentrun.constant;

/**
 * Log messages written just before an agent run request is refused.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunExceptionLogConstant {

    private AgentRunExceptionLogConstant() {
    }

    public static final String RUN_ALREADY_OPEN =
            "Agent run refused, the ticket has an open run: ticketId={}, agentUserId={}";
    public static final String RUN_OPENED_IN_PARALLEL =
            "Agent run refused, another run of the ticket was queued in parallel: ticketId={}, agentUserId={}";
    public static final String PLAN_RUN_CAP_REACHED =
            "Agent run refused, the ticket used its plan runs of the day: ticketId={}, agentUserId={}, planRuns={}";
    public static final String RUN_NOT_FOUND =
            "Agent run not found: runId={}, organizationId={}";
    public static final String RUN_OF_ANOTHER_AGENT =
            "Agent run refused, it belongs to another agent: runId={}, callerId={}";
    public static final String RUN_NOT_QUEUED =
            "Agent run refused, it is not queued: runId={}, state={}";
    public static final String RUN_PLAN_TEXT_MISSING =
            "Agent run cannot start, the ticket text of its approved plan is missing: runId={}, planId={}";
    public static final String RUN_TICKET_CLOSED =
            "Agent run cancelled at its start, its ticket is gone, DONE or no longer assigned to it: runId={}, ticketId={}";
    public static final String RUN_NOT_RUNNING =
            "Agent run call refused, the run is not running: runId={}, state={}";
    public static final String RUN_AGENT_BUSY =
            "Agent run start refused, its agent runs as many runs as it may: runId={}, agentUserId={}, running={}";
    public static final String RUN_PLAN_NOT_SUBMITTED =
            "Agent run finish refused, the plan run submitted no plan: runId={}";
    public static final String RUN_NOT_PLAN_RUN =
            "Agent plan refused, the run is not a plan run: runId={}, kind={}";
    public static final String RUN_NOTHING_TO_RETRY =
            "Agent run retry refused, the ticket has no run to retry or is done: ticketId={}";
    public static final String RUN_AGENT_NOT_STARTABLE =
            "Agent run retry refused, its agent is not assigned or cannot be started: ticketId={}, agentUserId={}";
    public static final String PLAN_REPOSITORY_NOT_ALLOWED =
            "Agent plan refused, the repository is not allowed for agent runs: runId={}, repository={}";
    public static final String PLAN_FILE_SCOPE_INVALID =
            "Agent plan refused, a file scope entry is not a repository path: runId={}";
    public static final String PLAN_STORED_IN_PARALLEL =
            "Agent plan refused, another version of the ticket was stored at the same time: runId={}, ticketId={}";
    public static final String PULL_REQUEST_REPORT_INVALID =
            "Agent run finish refused, the run kind and the pull request report do not match: runId={}, kind={}";
    public static final String PULL_REQUEST_URL_INVALID =
            "Agent run finish refused, the pull request URL is not a GitHub pull request: runId={}";
    public static final String PULL_REQUEST_REPOSITORY_MISMATCH =
            "Agent run finish refused, the pull request is in another repository: runId={}, repository={}, expected={}";
    public static final String PULL_REQUEST_FROM_FORK =
            "Agent run finish refused, the pull request comes from another repository: runId={}, headRepository={}, repository={}";
    public static final String PULL_REQUEST_BRANCH_MISMATCH =
            "Agent run finish refused, the pull request comes from another branch: runId={}, branch={}, expected={}";
    public static final String PULL_REQUEST_ALREADY_LINKED =
            "Agent run finish refused, the pull request or an open one of the ticket is linked already: runId={}, "
                    + "repository={}, number={}";
    public static final String PULL_REQUEST_NOT_OPEN =
            "Agent run finish refused, the pull request is not open: runId={}, repository={}, number={}, state={}";
    public static final String PULL_REQUEST_NOT_FOUND =
            "Agent run finish refused, GitHub has no such pull request: runId={}, repository={}, number={}";
    public static final String GITHUB_NOT_CONFIGURED =
            "Agent run finish refused, GitHub is not connected for the organization: runId={}, organizationId={}";
    public static final String GITHUB_REPOSITORY_NOT_FOUND =
            "Agent run finish refused, the GitHub installation has no such repository: runId={}, repository={}";
    public static final String TICKET_NOT_IN_BOARD =
            "Agent run call refused, the board has no such ticket: boardId={}, ticketId={}";
    public static final String PLAN_NOT_FOUND =
            "Agent plan decision refused, the ticket has no such plan: planId={}, ticketId={}";
    public static final String PLAN_NOT_LATEST_PROPOSED = "Agent plan decision refused, the version is not the "
            + "latest proposed one: planId={}, state={}, versionNumber={}, latestVersionNumber={}";
    public static final String PLAN_REJECTION_COMMENT_MISSING =
            "Agent plan rejection refused, the comment is missing: planId={}";
    public static final String DECIDER_NOT_APPROVER = "Agent plan decision refused, the caller is not an ADMIN or "
            + "OWNER of the organization: organizationId={}, userId={}, role={}";
    public static final String RUN_TICKET_NOT_TODO =
            "Agent plan run start refused, the ticket is not in TODO: ticketId={}, status={}";
    public static final String RUN_PLAN_APPROVED =
            "Agent plan run start refused, the ticket has an approved plan: ticketId={}";
    public static final String RUN_WAITING =
            "Agent run start refused, the run waits for another ticket: runId={}, waitingForTicketId={}";
    public static final String REVIEW_COMMENT_NOT_COUNTING =
            "Agent review send refused, a comment is not a counting comment: ticketId={}, commentKind={}, "
                    + "commentId={}";
    public static final String FIX_RUNS_USED =
            "Agent review send refused, the pull request used its fix runs: ticketId={}, fixRuns={}";
    public static final String TICKET_DONE = "Agent run call refused, the ticket is done: ticketId={}";
}
