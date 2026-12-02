package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the release gate on the workflow an agent run follows.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkflowServiceLogConstant {

    private AgentWorkflowServiceLogConstant() {
    }

    public static final String RUN_WORKFLOW_NOT_PUBLISHED =
            "Agent run failed, the release of its repository does not deliver its workflow: runId={}, ticketId={}, "
                    + "agentUserId={}, workflowPath={}";
}
