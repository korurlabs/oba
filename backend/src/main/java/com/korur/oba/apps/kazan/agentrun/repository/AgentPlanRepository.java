package com.korur.oba.apps.kazan.agentrun.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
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

    /**
     * @param runId the plan run
     * @return whether the run stored a plan version
     */
    boolean existsByRunId(UUID runId);

    /**
     * @param ticketId the ticket
     * @return the highest version number of the ticket's plans, 0 when it has none
     */
    @Query("SELECT COALESCE(MAX(p.versionNumber), 0) FROM AgentPlan p WHERE p.ticketId = :ticketId")
    int findMaxVersionNumber(@Param("ticketId") UUID ticketId);

    /**
     * Marks the ticket's PROPOSED versions SUPERSEDED, so only the newest version waits for a decision.
     *
     * @param ticketId   the ticket
     * @param proposed   {@link AgentPlanState#PROPOSED}
     * @param superseded {@link AgentPlanState#SUPERSEDED}
     * @param now        the moment of the change
     * @return the number of versions marked
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE AgentPlan p SET p.state = :superseded, p.updatedAt = :now
            WHERE p.ticketId = :ticketId AND p.state = :proposed
            """)
    int supersede(@Param("ticketId") UUID ticketId, @Param("proposed") AgentPlanState proposed,
                  @Param("superseded") AgentPlanState superseded, @Param("now") Instant now);

    /**
     * @param ticketId the ticket
     * @return every plan version of the ticket, oldest first
     */
    List<AgentPlan> findAllByTicketIdOrderByVersionNumberAsc(UUID ticketId);

    /**
     * @param id    the plan version
     * @param state the state it must be in
     * @return the plan version in the state
     */
    Optional<AgentPlan> findByIdAndState(UUID id, AgentPlanState state);
}
