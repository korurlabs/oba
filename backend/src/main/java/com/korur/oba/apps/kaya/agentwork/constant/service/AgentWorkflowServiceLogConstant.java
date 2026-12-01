package com.korur.oba.apps.kaya.agentwork.constant.service;

/**
 * Log messages of the agent workflow services.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AgentWorkflowServiceLogConstant {

    private AgentWorkflowServiceLogConstant() {
    }

    public static final String WORKFLOW_PUBLISHED =
            "Agent workflow version published and made active: organizationId={}, workflow={}, versionNumber={}, "
                    + "sha256={}, sourceCommit={}, publishedBy={}";
    public static final String RUN_WORKFLOW_NOT_PUBLISHED =
            "Agent run failed, its workflow has no published version: runId={}, ticketId={}, agentUserId={}, "
                    + "workflow={}";
}
