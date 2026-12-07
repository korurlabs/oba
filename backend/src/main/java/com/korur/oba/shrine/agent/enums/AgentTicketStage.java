package com.korur.oba.shrine.agent.enums;

/**
 * Where a ticket stands in its workflow, as agent work sees it. Agent work never imports the ticket app, so
 * it reads the stage on {@link com.korur.oba.shrine.agent.dto.AgentTicketView} through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader} and names it when it asks the ticket app to
 * move a ticket. The names match the ticket app's statuses one to one; the ticket app maps them by name in
 * {@link com.korur.oba.apps.kazan.ticket.helper.AgentTicketStageMapper}.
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

    // A person decided the work is done, or merged the agent's pull request.
    DONE
}
