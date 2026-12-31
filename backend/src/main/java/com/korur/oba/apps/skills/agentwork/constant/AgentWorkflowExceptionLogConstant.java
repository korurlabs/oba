package com.korur.oba.apps.skills.agentwork.constant;

/**
 * Log messages written just before a run is refused or fails for its workflow.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkflowExceptionLogConstant {

    private AgentWorkflowExceptionLogConstant() {
    }

    public static final String WORKFLOW_NOT_PUBLISHED =
            "Agent run refused, the release of its repository does not deliver its workflow: runId={}, "
                    + "organizationId={}, workflow={}";
}
