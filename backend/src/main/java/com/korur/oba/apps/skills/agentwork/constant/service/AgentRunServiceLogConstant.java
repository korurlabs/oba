package com.korur.oba.apps.skills.agentwork.constant.service;

/**
 * Log messages of the agent run services. They carry ids, kinds and states only, never ticket text.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunServiceLogConstant {

    private AgentRunServiceLogConstant() {
    }

    public static final String PLAN_RUN_QUEUING =
            "Queuing a plan run for an assignment: organizationId={}, ticketId={}, agentUserId={}, actorKind={}, "
                    + "actorId={}";
    public static final String PLAN_RUN_QUEUED =
            "Assignment of an agent handled: organizationId={}, ticketId={}, agentUserId={}, planRunQueued={}, "
                    + "runId={}";
    public static final String RUN_CLAIMED_FOR_FIRE =
            "Agent run claimed for a fire: organizationId={}, agentUserId={}, runId={}, kind={}";
    public static final String RUN_FIRE_RECORDED =
            "Agent run fire recorded: runId={}, status={}, httpStatus={}";
    public static final String DUTY_OF_RUN_LOCKING =
            "Locking the duty of a run to start: runId={}, dutyId={}";
    public static final String DUTY_OF_RUN_LOCKED =
            "Duty of a run to start locked, the run is still queued: runId={}, dutyId={}";
    public static final String TICKET_OF_RUN_LOCKING =
            "Locking the ticket of a run to start: runId={}, ticketId={}";
    public static final String TICKET_OF_RUN_LOCKED =
            "Ticket of a run to start locked and read: runId={}, ticketId={}, live={}";
    public static final String TICKET_OF_RUN_CHECKING =
            "Checking whether the ticket of a run to start is closed: runId={}, ticketId={}";
    public static final String TICKET_OF_RUN_CHECKED =
            "Ticket of a run to start checked: runId={}, ticketId={}, closed={}";
    public static final String WORKFLOW_OF_RUN_SELECTING =
            "Selecting the workflow of a run to start: runId={}, kind={}";
    public static final String WORKFLOW_OF_RUN_SELECTED =
            "Workflow of a run to start selected: runId={}, workflow={}";
    public static final String RUN_STARTED =
            "Agent run started: runId={}, agentUserId={}, kind={}, sessionId={}";
    public static final String RUN_CANCELLED =
            "Agent run cancelled: runId={}, ticketId={}, agentUserId={}, reason={}";
    public static final String OPEN_RUNS_OF_DUTY_CANCELLING =
            "Cancelling the open runs of a duty: organizationId={}, dutyId={}, reason={}";
    public static final String OPEN_RUNS_OF_DUTY_CANCELLED =
            "Open runs of a duty cancelled: organizationId={}, dutyId={}, openRunsFound={}";
    public static final String RUN_FAILED =
            "Agent run failed: runId={}, ticketId={}, agentUserId={}, reason={}";
    public static final String RUN_FINISHED =
            "Agent run finished: runId={}, ticketId={}, agentUserId={}, kind={}";
    public static final String DRILL_BUILD_FINISHED_WITHOUT_PULL_REQUEST =
            "Build run of a ticket worked without a pull request (a drill, or an incident with a playbook) "
                    + "finished, ticket moved to review: runId={}, ticketId={}, agentUserId={}";
    public static final String RUN_FAILED_BY_SESSION =
            "Agent run failed by its session: runId={}, ticketId={}, agentUserId={}, reason={}";
    public static final String RUN_RETRIED =
            "Agent run retried: organizationId={}, ticketId={}, agentUserId={}, failedRunId={}, runId={}, kind={}, "
                    + "userId={}";
    public static final String RUN_CANCELLED_BY_USER =
            "Agent run cancelled by a person: runId={}, ticketId={}, userId={}";
    public static final String PULL_REQUEST_LINKED =
            "Agent run pull request linked: runId={}, ticketId={}, repository={}, number={}";
    public static final String PLAN_SUBMITTING =
            "Submitting an agent plan: runId={}, agentUserId={}";
    public static final String PLAN_SUBMITTED =
            "Agent plan submitted: runId={}, ticketId={}, planId={}, versionNumber={}, superseded={}";
    public static final String STARTING_DUTY_CHECKING =
            "Checking an agent plan against the duty that started its ticket: runId={}, ticketId={}, repositoryId={}";
    public static final String STARTING_DUTY_CHECKED =
            "Agent plan checked against the duty that started its ticket: runId={}, dutyId={}";

    // Skips: nothing is wrong, the change starts nothing.
    public static final String NO_RUN_QUEUED =
            "Agent run not queued: organizationId={}, ticketId={}, userId={}, reason={}";
    public static final String NO_RUN_TO_FIRE =
            "No agent run to fire: organizationId={}, agentUserId={}, reason={}";
    public static final String RUN_ENDED_BEFORE_FIRE_RECORDED =
            "Agent run ended before its fire was recorded: runId={}, outcome={}";

    // Skip reasons.
    public static final String SKIP_ACTOR_NOT_PERSON = "the change was not made by a person";
    public static final String SKIP_NOT_FIREABLE = "not an agent that can be started";
    public static final String SKIP_TICKET_NOT_TODO = "the ticket is not in TODO";
    public static final String SKIP_PLAN_APPROVED = "the ticket has an approved plan";
    public static final String SKIP_TICKET_UNKNOWN = "the ticket is deleted or belongs to another organization";
    public static final String SKIP_NOTHING_QUEUED = "nothing queued";
    public static final String SKIP_AGENT_BUSY = "the agent runs as many runs as it may";
    public static final String SKIP_FIRE_BUDGET_USED = "the routine's fire budget for the hour is used";

    public static final String DECISION_SKIPPED =
            "Agent plan decision queued no run: planId={}, ticketId={}, reason={}";
    public static final String DECISION_QUEUED =
            "Agent plan decision queued a run: planId={}, ticketId={}, runId={}, kind={}";
    public static final String BUILD_WAITS =
            "Agent build run waits for another ticket: runId={}, ticketId={}, waitingForTicketId={}, paths={}";
    public static final String PLAN_RUN_STARTED_BY_USER =
            "Agent plan run queued by a person: runId={}, ticketId={}, agentUserId={}, userId={}";
    public static final String TICKET_BY_DUTY_RUN_STARTING =
            "Starting work on a ticket by a duty run: dutyRunId={}, ticketId={}, agentUserId={}";
    public static final String TICKET_BY_DUTY_RUN_STARTED =
            "Work on a ticket started by a duty run: dutyRunId={}, ticketId={}, runId={}";
    public static final String PLAN_RUN_QUEUED_BY_DUTY =
            "Agent plan run queued by a duty: runId={}, ticketId={}, agentUserId={}, dutyId={}, dutyRunId={}";
    public static final String COMMENT_OF_STARTING_DUTY_BUILDING =
            "Building the ticket comment of the duty that starts work: dutyId={}";
    public static final String COMMENT_OF_STARTING_DUTY_BUILT =
            "Ticket comment of the duty that starts work built: dutyId={}";
    public static final String ORGANIZATION_OF_DUTY_NOT_ACTIVE =
            "Organization of a duty is not active: organizationId={}, dutyId={}";
    public static final String DAILY_START_NOT_DUE =
            "Daily start of a duty is not due: organizationId={}, dutyId={}";
    public static final String DAILY_RUNS_USED =
            "Duty used its runs of the day: organizationId={}, dutyId={}";
    public static final String DUTY_HAS_OPEN_RUN =
            "Duty still has an open run: organizationId={}, dutyId={}";
    public static final String AGENT_OF_DUTY_NOT_STARTABLE =
            "Agent of a duty can not be started: organizationId={}, dutyId={}, agentUserId={}";
    public static final String ENDED_DAY_NOT_TO_CHECK =
            "Ended day of a duty is not to be checked: organizationId={}, dutyId={}, today={}";
    public static final String DAY_NOT_WITHOUT_RUN =
            "Duty had a run on the day or was not due yet: organizationId={}, dutyId={}, day={}, runsOfTheDay={}";
    public static final String SKIP_PLAN_NOT_LATEST = "the plan is no longer the latest version";
    public static final String SKIP_PLAN_NOT_DECIDED = "the plan is not decided";
    public static final String SKIP_TICKET_DONE = "the ticket is done or gone";
    public static final String SKIP_RUN_OPEN = "the ticket has an open run, whose end queues the decision";
    public static final String SKIP_ALREADY_QUEUED = "the decision already queued its run";
    public static final String SKIP_REJECTED_TOO_OFTEN = "the ticket has too many rejected plan versions";
    public static final String SKIP_PLAN_RUN_LIMIT_REACHED = "the ticket used its plan runs of the day";
}
