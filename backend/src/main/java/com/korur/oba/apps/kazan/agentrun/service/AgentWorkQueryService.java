package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentWorkResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations behind the agent panel of a ticket.
 */
public interface AgentWorkQueryService {

    /**
     * Reads everything the agent panel of a ticket shows: the runs, the plan versions with their decisions,
     * the pull request of the ticket's agent runs and the review on it a person may still send to the agent.
     * Any member of the board reads it, an agent session included, because reading starts no work.
     *
     * The review is read on GitHub only while the pull request is open. When the organization has no GitHub
     * connection or GitHub cannot be read, the list stays empty and the response says the review is
     * unavailable, so a reader never takes part of the review for all of it.
     *
     * @param user           the caller
     * @param organizationId the organization
     * @param boardId        the ticket's board
     * @param ticketId       the ticket
     * @return the ticket's agent work
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_BOARD_FOUND, NOT_TICKET_FOUND
     *         or NOT_BOARD_MEMBER_FOUND when the board or ticket is not there or the caller is not on the board
     */
    AgentWorkResponse getAgentWork(User user, UUID organizationId, UUID boardId, UUID ticketId);
}
