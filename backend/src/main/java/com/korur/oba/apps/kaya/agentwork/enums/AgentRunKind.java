package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * What an agent run does. On a ticket a plan comes first, and every other
 * ticket kind works from the approved plan; a DRILL run executes a compliance
 * drill run and has no ticket.
 */
public enum AgentRunKind {

    // Researches the ticket and proposes a plan version for a person to decide.
    PLAN,

    // Builds the approved plan and opens the pull request.
    BUILD,

    // Fixes the review comments a person sent to the agent.
    FIX,

    // Fixes the checks that failed on the pull request.
    CI_FIX,

    // Executes the steps of a compliance drill run and completes it.
    DRILL
}
