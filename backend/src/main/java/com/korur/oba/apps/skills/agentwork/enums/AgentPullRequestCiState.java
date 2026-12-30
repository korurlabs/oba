package com.korur.oba.apps.skills.agentwork.enums;

/**
 * The verdict of the workflow runs on the head of a pull request an agent run
 * opened.
 */
public enum AgentPullRequestCiState {

    // Workflow runs on the head have not all finished yet.
    PENDING,

    // Every workflow run on the head succeeded.
    GREEN,

    // A workflow run on the head failed.
    RED,

    // No workflow runs on the head, so there is no verdict.
    NONE
}
