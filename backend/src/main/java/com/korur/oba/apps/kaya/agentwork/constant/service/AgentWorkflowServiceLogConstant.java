package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the workflows agent runs are served from the organization's packs.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkflowServiceLogConstant {

    private AgentWorkflowServiceLogConstant() {
    }

    public static final String RUN_WORKFLOW_NOT_PUBLISHED =
            "Agent run failed, no required pack delivers its workflow: runId={}, ticketId={}, agentUserId={}, "
                    + "workflow={}";
    public static final String WORKFLOW_SERVED =
            "Agent workflow found in a required pack: organizationId={}, workflow={}, packId={}, versionId={}, "
                    + "workflowId={}";
    public static final String WORKFLOW_NOT_IN_PACKS =
            "No required pack delivers the agent workflow: organizationId={}, workflow={}, requiredPacks={}";
    public static final String WORKFLOW_BLANK =
            "The agent workflow a required pack delivers is blank, so it is not served: organizationId={}, "
                    + "workflow={}, packId={}, versionId={}, workflowId={}";
}
