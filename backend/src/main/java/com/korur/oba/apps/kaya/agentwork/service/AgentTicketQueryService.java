package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;

/**
 * Read operations on Kaya's copy of the tickets its agents are assigned to. Agent work reads a ticket only
 * here, never from the ticket app.
 */
public interface AgentTicketQueryService {

    /**
     * @param ticketId the ticket, may be null
     * @return the copy of the ticket while it is not deleted; empty for a null id
     */
    Optional<AgentTicket> findLive(UUID ticketId);

    /**
     * @param ticketId    the ticket
     * @param agentUserId the agent
     * @return whether the agent is still among the ticket's assignees
     */
    boolean isAgentAssigned(UUID ticketId, UUID agentUserId);
}
