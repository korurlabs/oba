package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * What an agent run does on its ticket. A plan comes first; every other kind
 * works from the approved plan.
 */
public enum AgentRunKind {

    // Researches the ticket and proposes a plan version for a person to decide.
    PLAN,

    // Builds the approved plan and opens the pull request.
    BUILD,

    // Fixes the review comments a person sent to the agent.
    FIX,

    // Fixes the checks that failed on the pull request.
    CI_FIX
}
