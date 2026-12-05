package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;

/**
 * Published by the ticket app inside the transaction of a change that closes tickets: a move to DONE, which
 * names one ticket, or a delete, which names the ticket with every sub-ticket the delete takes along. An
 * agent's open work on any of them ends in the same transaction, so a rolled-back change ends nothing.
 *
 * @param organizationId organization of the tickets' board
 * @param ticketIds      the closed tickets, not empty
 * @param closure        whether the tickets were moved to DONE or deleted
 */
public record AgentTicketClosedEvent(UUID organizationId, List<UUID> ticketIds, AgentTicketClosure closure) {

    public AgentTicketClosedEvent {
        ticketIds = List.copyOf(ticketIds);
    }
}
