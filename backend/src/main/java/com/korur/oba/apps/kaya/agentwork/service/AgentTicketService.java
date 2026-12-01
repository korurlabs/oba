package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Write operations on Kaya's copy of the tickets its agents are assigned to. Every write joins the
 * caller's transaction, the one of the ticket change the ticket app published, so the copy commits with
 * the change.
 */
public interface AgentTicketService {

    /**
     * Records the ticket as it is now, creating its copy when there is none. A copy of a deleted ticket is
     * live again: the ticket app publishes only live tickets.
     *
     * @param organizationId organization of the ticket's board
     * @param boardId        the ticket's board
     * @param ticketId       the ticket
     * @param key            the ticket's key
     * @param title          the ticket's title
     * @param description    the ticket's description, or null
     * @param stage          the ticket's stage
     */
    void recordTicket(UUID organizationId, UUID boardId, UUID ticketId, String key, String title,
                      String description, AgentTicketStage stage);

    /**
     * Records an assignee added to a ticket, when the assignee is an agent of the organization: the ticket
     * as it is now and the agent among its assignees. A person is not recorded.
     *
     * @param organizationId organization of the ticket's board
     * @param boardId        the ticket's board
     * @param ticketId       the ticket
     * @param key            the ticket's key
     * @param title          the ticket's title
     * @param description    the ticket's description, or null
     * @param stage          the ticket's stage
     * @param assigneeUserId the added assignee
     * @return true when the assignee is an agent and was recorded
     */
    boolean recordAssigned(UUID organizationId, UUID boardId, UUID ticketId, String key, String title,
                           String description, AgentTicketStage stage, UUID assigneeUserId);

    /**
     * Removes the given users from the agents of the ticket; people among them change nothing.
     *
     * @param ticketId the ticket
     * @param userIds  the removed assignees
     */
    void recordUnassigned(UUID ticketId, List<UUID> userIds);

    /**
     * Records tickets as moved to DONE or deleted. A ticket without a copy is skipped: no agent was ever
     * assigned to it.
     *
     * @param ticketIds the closed tickets
     * @param closure   whether they were moved to DONE or deleted
     */
    void recordClosed(List<UUID> ticketIds, AgentTicketClosure closure);
}
