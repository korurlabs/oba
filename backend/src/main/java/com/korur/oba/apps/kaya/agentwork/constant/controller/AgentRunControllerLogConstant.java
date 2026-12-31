package com.korur.oba.apps.kaya.agentwork.constant.controller;

/**
 * Log messages of the agent run controllers.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunControllerLogConstant {

    private AgentRunControllerLogConstant() {
    }

    public static final String NEXT_RUN_REQUEST = "Received request to get the next agent run";
    public static final String NEXT_RUN_COMPLETED = "Get next agent run request completed";

    public static final String START_RUN_REQUEST = "Received request to start agent run";
    public static final String START_RUN_COMPLETED = "Start agent run request completed";

    public static final String SUBMIT_PLAN_REQUEST = "Received request to submit agent plan";
    public static final String SUBMIT_PLAN_COMPLETED = "Submit agent plan request completed";

    public static final String ADD_JOURNAL_ENTRY_REQUEST = "Received request to add a journal entry of an agent run";
    public static final String ADD_JOURNAL_ENTRY_COMPLETED = "Add journal entry request completed";

    public static final String PROPOSE_ACTION_REQUEST = "Received request to propose an action by a duty run";
    public static final String PROPOSE_ACTION_COMPLETED = "Propose action request completed";

    public static final String START_TICKET_REQUEST = "Received request to start work on a ticket by a duty run";
    public static final String START_TICKET_COMPLETED = "Start work on ticket request completed";

    public static final String FINISH_RUN_REQUEST = "Received request to finish agent run";
    public static final String FINISH_RUN_COMPLETED = "Finish agent run request completed";

    public static final String FAIL_RUN_REQUEST = "Received request to fail agent run";
    public static final String FAIL_RUN_COMPLETED = "Fail agent run request completed";

    public static final String RETRY_RUN_REQUEST = "Received request to retry agent run";
    public static final String RETRY_RUN_COMPLETED = "Retry agent run request completed";

    public static final String CANCEL_RUN_REQUEST = "Received request to cancel agent run";
    public static final String CANCEL_RUN_COMPLETED = "Cancel agent run request completed";

    public static final String GET_AGENT_WORK_REQUEST = "Received request to get the agent work of a ticket";
    public static final String GET_AGENT_WORK_COMPLETED = "Get agent work request completed";

    public static final String START_PLAN_RUN_REQUEST = "Received request to start agent plan run";
    public static final String START_PLAN_RUN_COMPLETED = "Start agent plan run request completed";

    public static final String LIST_RUNS_REQUEST = "Received request to list the agent runs";
    public static final String LIST_RUNS_COMPLETED = "List agent runs request completed";

    public static final String PUSH_ALLOWANCE_REQUEST = "Received request to get the push allowance of an agent";
    public static final String PUSH_ALLOWANCE_COMPLETED = "Get push allowance request completed";
}
