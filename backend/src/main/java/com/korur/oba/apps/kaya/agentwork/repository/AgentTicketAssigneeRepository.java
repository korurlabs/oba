package com.korur.oba.apps.kaya.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicketAssignee;

/**
 * Repository interface for {@link AgentTicketAssignee} entity database operations.
 */
@Repository
public interface AgentTicketAssigneeRepository extends JpaRepository<AgentTicketAssignee, UUID>,
        JpaSpecificationExecutor<AgentTicketAssignee> {

    /**
     * @param ticketId    the ticket
     * @param agentUserId the agent
     * @return whether the agent is among the ticket's assignees
     */
    boolean existsByTicketIdAndAgentUserId(UUID ticketId, UUID agentUserId);

    /**
     * @param ticketId the ticket
     * @return the ticket's agent assignees
     */
    List<AgentTicketAssignee> findAllByTicketId(UUID ticketId);

    /**
     * Removes the given users from the ticket's agent assignees; a person among them matches no row.
     *
     * @param ticketId the ticket
     * @param userIds  the removed users
     * @return the number of agents removed
     */
    long deleteByTicketIdAndAgentUserIdIn(UUID ticketId, Collection<UUID> userIds);
}
