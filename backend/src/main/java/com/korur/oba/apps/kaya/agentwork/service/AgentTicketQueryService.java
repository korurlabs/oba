package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
     * Reads the copies of several tickets, deleted ones included, for a list of runs that names the ticket
     * each run worked on, also a ticket deleted since.
     *
     * @param ticketIds the tickets; may be empty
     * @return the copy per ticket id; a ticket whose row was removed has no entry
     */
    Map<UUID, AgentTicket> findAllByIds(Collection<UUID> ticketIds);

    /**
     * Finds the ticket a person names by its board in an organization, so a ticket of another board or
     * organization reads as unknown.
     *
     * @param organizationId the organization of the request
     * @param boardId        the board the request names
     * @param ticketId       the ticket
     * @return the copy of the ticket while it is not deleted and sits on that board of that organization
     */
    Optional<AgentTicket> findLiveOnBoard(UUID organizationId, UUID boardId, UUID ticketId);

    /**
     * @param ticketId the ticket
     * @return the agents assigned to the ticket
     */
    List<UUID> findAssignedAgentIds(UUID ticketId);

    /**
     * Reads the copy with a query of its own, so a copy loaded earlier in the transaction does not hide a
     * change committed since.
     *
     * @param organizationId the ticket's organization
     * @param ticketId       the ticket
     * @return whether the ticket has a copy in the organization that is not deleted
     */
    boolean isLive(UUID organizationId, UUID ticketId);

    /**
     * @param ticketId    the ticket
     * @param agentUserId the agent
     * @return whether the agent is still among the ticket's assignees
     */
    boolean isAgentAssigned(UUID ticketId, UUID agentUserId);
}
