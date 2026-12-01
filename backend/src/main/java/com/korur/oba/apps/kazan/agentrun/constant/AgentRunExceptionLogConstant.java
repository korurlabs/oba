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
}
