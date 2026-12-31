package com.korur.oba.apps.kaya.agentwork.constant.controller;

/**
 * Response messages of the agent run controllers.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentRunControllerResponseConstant {

    private AgentRunControllerResponseConstant() {
    }

    public static final String RESPONSE_NEXT_RUN_RETRIEVED = "Next agent run retrieved successfully";
    public static final String RESPONSE_RUN_STARTED = "Agent run started successfully";
    public static final String RESPONSE_PLAN_SUBMITTED = "Agent plan submitted successfully";
    public static final String RESPONSE_JOURNAL_ENTRY_ADDED = "Journal entry added successfully";
    public static final String RESPONSE_ACTION_PROPOSED = "Action proposed successfully";
    public static final String RESPONSE_TICKET_STARTED = "Work on the ticket started successfully";
    public static final String RESPONSE_RUN_FINISHED = "Agent run finished successfully";
    public static final String RESPONSE_RUN_FAILED = "Agent run failure recorded successfully";
    public static final String RESPONSE_RUN_RETRIED = "Agent run queued again successfully";
    public static final String RESPONSE_RUN_CANCELLED = "Agent run cancelled successfully";
    public static final String RESPONSE_AGENT_WORK_RETRIEVED = "Agent work retrieved successfully";
    public static final String RESPONSE_RUNS_RETRIEVED = "Agent runs retrieved successfully";
    public static final String RESPONSE_PLAN_RUN_QUEUED = "Agent plan run queued successfully";
    public static final String RESPONSE_PUSH_ALLOWANCE_RETRIEVED = "Push allowance retrieved successfully";
}
