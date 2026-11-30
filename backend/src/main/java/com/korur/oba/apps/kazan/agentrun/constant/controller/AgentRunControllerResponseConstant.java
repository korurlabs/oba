package com.korur.oba.apps.kazan.agentrun.constant.controller;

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
}
