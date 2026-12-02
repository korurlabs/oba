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
    public static final String RESPONSE_RUN_FINISHED = "Agent run finished successfully";
    public static final String RESPONSE_RUN_FAILED = "Agent run failure recorded successfully";
    public static final String RESPONSE_RUN_RETRIED = "Agent run queued again successfully";
    public static final String RESPONSE_RUN_CANCELLED = "Agent run cancelled successfully";
    public static final String RESPONSE_AGENT_WORK_RETRIEVED = "Agent work retrieved successfully";
    public static final String RESPONSE_RUNS_RETRIEVED = "Agent runs retrieved successfully";
    public static final String RESPONSE_PLAN_RUN_QUEUED = "Agent plan run queued successfully";
    public static final String RESPONSE_REVIEW_SENT = "Review sent to agent successfully";
    public static final String RESPONSE_REVIEW_PENDING = "Review stored, it is sent when the open run ends";
}
