package com.korur.oba.shrine.agent.enums;

/**
 * Where an agent's work on one ticket stands, as the agent's daily update card shows it. Agent work in Skills
 * names the phase when its run, plan or pull request changes, in
 * {@link com.korur.oba.shrine.agent.event.AgentTicketPhaseChangedEvent} and on its notices, and Kazan draws it as
 * the note and the percentage of the ticket's line on the card. It lives here because the two apps never import
 * each other.
 */
public enum AgentWorkPhase {

    // A plan run researches the ticket and writes a plan.
    PLANNING,

    // The agent's plan waits for a person to approve it or request changes.
    PLAN_WAITING,

    // The approved plan's build run is queued and waits for its session to start.
    BUILD_QUEUED,

    // The build run waits for another ticket's build that changes the same files.
    BUILD_WAITING,

    // A build run works on the approved plan.
    BUILDING,

    // The build opened its pull request, and its checks run.
    PR_OPEN,

    // A run fixes the review comments or the failed checks of the pull request.
    FIXING,

    // The pull request's checks passed, or none ran, and it waits for a person's review.
    IN_REVIEW,

    // The pull request was merged into the default branch, which finished the ticket.
    DONE,

    // The agent's work stopped and the ticket went back to TODO, for a person to retry or take over.
    BACK_TO_TODO,

    // The agent was assigned, but no plan run started.
    NOT_STARTED
}
