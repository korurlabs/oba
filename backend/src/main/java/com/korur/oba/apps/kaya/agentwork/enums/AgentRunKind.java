package com.korur.oba.apps.kaya.agentwork.enums;

/**
 * What an agent run does on its ticket. A plan comes first and every other
 * code kind works from the approved plan; a DRILL run executes the drill
 * ticket a compliance drill's Start opened, with no plan and no pull request.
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

    // Executes a drill ticket: works its steps, comments the results and closes the ticket.
    DRILL
}
