package com.korur.oba.apps.kazan.agentrun.constant.controller;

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

    public static final String DECIDE_PLAN_REQUEST = "Received request to decide agent plan";
    public static final String DECIDE_PLAN_COMPLETED = "Decide agent plan request completed";

    public static final String START_PLAN_RUN_REQUEST = "Received request to start agent plan run";
    public static final String START_PLAN_RUN_COMPLETED = "Start agent plan run request completed";

    public static final String SEND_REVIEW_REQUEST = "Received request to send review to agent";
    public static final String SEND_REVIEW_COMPLETED = "Send review to agent request completed";
}
