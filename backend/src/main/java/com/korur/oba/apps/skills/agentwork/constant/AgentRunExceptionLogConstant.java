package com.korur.oba.apps.skills.agentwork.constant;

/**
 * Log messages written just before an agent run request is refused, when the merge of an agent's pull
 * request is kept from moving its ticket to DONE, and when the run that opened an agent's pull request is gone.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunExceptionLogConstant {

    private AgentRunExceptionLogConstant() {
    }

    public static final String RUN_ALREADY_OPEN =
            "Agent run refused, the ticket has an open run: ticketId={}, agentUserId={}";
    public static final String RUN_OPENED_IN_PARALLEL =
            "Agent run refused, another run of the ticket was queued in parallel: ticketId={}, agentUserId={}";
    public static final String PLAN_RUN_LIMIT_REACHED =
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
    public static final String PLAN_REPOSITORY_NOT_OF_DUTY =
            "Agent plan refused, the repository is not the one of the duty that started the ticket, or that duty is "
                    + "gone: runId={}, dutyId={}, repositoryId={}";
    public static final String PLAN_FILE_SCOPE_INVALID =
            "Agent plan refused, a file scope entry is not a repository path: runId={}";
    public static final String PLAN_FILE_SCOPE_EMPTY =
            "Agent plan refused, the file scope is empty and the ticket is not worked without a pull request (a drill, or an incident with a playbook): runId={}";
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
    public static final String MERGED_OUTSIDE_DEFAULT_BRANCH =
            "Agent pull request merged outside the default branch, the ticket is not moved to DONE and the shares "
                    + "stay as they are: pullRequestId={}, number={}, baseRef={}, defaultBranch={}, ticketId={}";
    public static final String TICKET_NOT_DONE_AGENT_UNASSIGNED =
            "Agent pull request merged after the agent was unassigned, the ticket keeps its status: "
                    + "pullRequestId={}, number={}, ticketId={}, agentUserId={}";
    public static final String RUN_OF_PULL_REQUEST_MISSING =
            "The run that opened an agent pull request is gone, nothing is written in its name: pullRequestId={}, "
                    + "runId={}";
    public static final String PUSH_WITHOUT_SESSION_ID =
            "Push asked without a session id: organizationId={}, agentUserId={}, repository={}, branch={}, "
                    + "required={}";
    public static final String GITHUB_NOT_CONFIGURED =
            "Agent run finish refused, GitHub is not connected for the organization: runId={}, organizationId={}";
    public static final String GITHUB_REPOSITORY_NOT_FOUND =
            "Agent run finish refused, the GitHub installation has no such repository: runId={}, repository={}";
    public static final String TICKET_NOT_IN_BOARD =
            "Agent run call refused, the board has no such ticket: boardId={}, ticketId={}";
    public static final String RUN_TICKET_NOT_TODO =
            "Agent plan run start refused, the ticket is not in TODO: ticketId={}, status={}";
    public static final String RUN_PLAN_APPROVED =
            "Agent plan run start refused, the ticket has an approved plan: ticketId={}";
    public static final String RUN_WAITING =
            "Agent run start refused, the run waits for another ticket: runId={}, waitingForTicketId={}";
    public static final String RUN_OF_DUTY_NOT_STARTED =
            "Agent run start refused and the run cancelled, its duty no longer wants it: runId={}, dutyId={}";
    public static final String RUN_DUTY_MISSING =
            "The duty of an agent run is missing: runId={}, dutyId={}";
    public static final String RUN_NOT_DUTY_RUN =
            "Agent run call refused, the run is not a duty run: runId={}, kind={}";
    public static final String RUN_DUTY_NOT_ACTIVE_FOR_AGENT =
            "Agent run call refused, its duty is stopped, paused, gone or belongs to another agent: runId={}, dutyId={}";
    public static final String DUTY_TICKET_START_LIMIT_REACHED =
            "Duty ticket start refused, the duty used its ticket starts of the window: runId={}, dutyId={}, starts={}";
    public static final String DUTY_TICKET_TO_START_NOT_FOUND =
            "Duty ticket start refused, the ticket is not found: runId={}, ticketId={}";
    public static final String DUTY_TICKET_NOT_MADE_BY_AGENT =
            "Duty ticket start refused, the agent of the run did not create the ticket: runId={}, ticketId={}";
    public static final String DUTY_TICKET_HAD_RUN =
            "Duty ticket start refused, the ticket already had an agent run: runId={}, ticketId={}";
    public static final String DUTY_TICKET_NOT_NEW =
            "Duty ticket start refused, the ticket is older than the run, had an assignee or is a successor: runId={}, "
                    + "ticketId={}";
    public static final String DUTY_TICKET_TO_START_NOT_TODO =
            "Duty ticket start refused, the ticket is not in TODO: runId={}, ticketId={}";
    public static final String RUN_NOT_FIRED_SESSION =
            "Agent run start from another session than the one the fire started: runId={}, agentUserId={}, "
                    + "required={}";
    public static final String RUN_WITHOUT_FIRED_SESSION =
            "Agent run start without a fired session id: runId={}, agentUserId={}, required={}";
}
