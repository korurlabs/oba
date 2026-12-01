package com.korur.oba.shrine.agent.enums;

/**
 * Where a ticket stands in its workflow, as agent work sees it. Agent work keeps its own copy of the
 * tickets its agents are assigned to and never reads the ticket app, so the stage travels on the agent
 * ticket events. The names match the ticket app's statuses one to one; the ticket app maps them by name.
 */
public enum AgentTicketStage {

    // The ticket waits to be worked on; the only stage in which an agent plans it.
    TODO,

    // The ticket is being worked on.
    IN_PROGRESS,

    // The ticket waits on someone outside the team.
    WAITING_FOR_THIRD_PARTY,

    // The ticket's work waits for review.
    IN_REVIEW,

    // A person decided the work is done.
    DONE
}
