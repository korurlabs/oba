package com.korur.oba.apps.kazan.agentrun.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;

/**
 * Repository interface for AgentPlan entity database operations.
 */
@Repository
public interface AgentPlanRepository extends JpaRepository<AgentPlan, UUID> {

    /**
     * @param ticketId the ticket
     * @param state    the plan state
     * @return whether a plan version of the ticket is in the state
     */
    boolean existsByTicketIdAndState(UUID ticketId, AgentPlanState state);

    /**
     * @param organizationId the organization
     * @param id             the plan version
     * @return the plan version of the organization
     */
    Optional<AgentPlan> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
