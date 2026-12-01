package com.korur.oba.shrine.agent.enums;

/**
 * How a ticket left an agent's reach, named on {@link com.korur.oba.shrine.agent.event.AgentTicketClosedEvent}
 * so the agent work it ends records why.
 */
public enum AgentTicketClosure {

    // A person moved the ticket to DONE: the work is finished.
    DONE,

    // A person deleted the ticket, or a parent ticket that took it along.
    DELETED
}
