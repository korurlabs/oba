package com.korur.oba.apps.kazan.agentrun.constant;

/**
 * Log messages written just before a workflow request is refused or a run fails for its workflow.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkflowExceptionLogConstant {

    private AgentWorkflowExceptionLogConstant() {
    }

    public static final String PUBLISHER_NOT_ADMIN =
            "Agent workflow publish refused, the caller is not an ADMIN: organizationId={}, userId={}, role={}";
    public static final String WORKFLOW_NOT_PUBLISHED =
            "Agent run refused, its workflow has no published version: runId={}, organizationId={}, workflow={}";
}
