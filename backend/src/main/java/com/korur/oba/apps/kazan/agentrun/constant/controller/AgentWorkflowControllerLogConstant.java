package com.korur.oba.apps.kazan.agentrun.constant.controller;

/**
 * Log message constants for agent workflow controller operations.
 */
public final class AgentWorkflowControllerLogConstant {

    private AgentWorkflowControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String AGENT_WORKFLOW_PUBLISH_REQUEST = "Received request to publish an agent workflow version";
    public static final String AGENT_WORKFLOW_PUBLISH_COMPLETED = "Publish agent workflow version request completed";

    public static final String AGENT_WORKFLOW_LIST_REQUEST = "Received request to list the active agent workflow versions";
    public static final String AGENT_WORKFLOW_LIST_COMPLETED = "List active agent workflow versions request completed";
}
