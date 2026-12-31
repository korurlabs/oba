package com.korur.oba.apps.skills.agentwork.enums;

/**
 * The state of a pull request an agent run opened, as GitHub reports it. At
 * most one pull request of a ticket is OPEN.
 */
public enum AgentPullRequestState {

    // Open on GitHub.
    OPEN,

    // Merged on GitHub.
    MERGED,

    // Closed on GitHub without a merge.
    CLOSED
}
