package com.korur.oba.apps.skills.agentwork.constant.service;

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
    public static final String DUTY_WORKFLOW_NOT_USABLE =
            "Workflow of a duty run cannot be used: runId={}, dutyId={}, repositoryId={}, workflowPath={}, cause={}";

    // Causes that keep a duty run from its workflow.
    public static final String CAUSE_REPOSITORY_NOT_ACTIVE = "the repository of the duty is archived or gone";
    public static final String CAUSE_REPOSITORY_NOT_ON_GITHUB =
            "the repository of the duty is not on github.com under a name GitHub allows";
    public static final String CAUSE_NO_RELEASE = "the repository of the duty has no release";
    public static final String CAUSE_WORKFLOW_NOT_IN_RELEASE =
            "the latest release of the duty's repository does not hold the workflow";
}
