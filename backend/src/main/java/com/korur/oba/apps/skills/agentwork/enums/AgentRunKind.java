package com.korur.oba.apps.skills.agentwork.enums;

/**
 * What an agent run does. A run on a ticket starts with a plan, and its other
 * kinds work from the approved plan. A run of a standing duty has no ticket
 * and no plan.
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

    // Does the work of a standing duty once, without a ticket.
    DUTY
}
