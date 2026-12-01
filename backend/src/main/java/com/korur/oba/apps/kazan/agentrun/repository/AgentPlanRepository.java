package com.korur.oba.apps.kazan.agentrun.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPullRequestState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;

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
     * @param ticketId the ticket
     * @return every plan version of the ticket, newest first
     */
    List<AgentPlan> findAllByTicketIdOrderByVersionNumberDesc(UUID ticketId);

    /**
     * @param id    the plan version
     * @param state the state it must be in
     * @return the plan version in the state
     */
    Optional<AgentPlan> findByIdAndState(UUID id, AgentPlanState state);

    /**
     * Finds a plan version and locks its row until the transaction ends, so a decision and a new version
     * of the same ticket never cross.
     *
     * @param id the plan version
     * @return the version, locked
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM AgentPlan p WHERE p.id = :id")
    Optional<AgentPlan> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Counts the versions of a ticket in a state.
     *
     * @param ticketId the ticket
     * @param state    the state
     * @return the number of versions
     */
    long countByTicketIdAndState(UUID ticketId, AgentPlanState state);

    /**
     * Finds the newest version of a ticket's plan.
     *
     * @param ticketId the ticket
     * @return the version with the highest number
     */
    Optional<AgentPlan> findFirstByTicketIdOrderByVersionNumberDesc(UUID ticketId);

    /**
     * Lists the approved versions whose BUILD run was never queued: each is the newest version of its
     * ticket, has no BUILD run of its own, and its ticket has no open run, whose end would queue it.
     *
     * @param approved   {@link AgentPlanState#APPROVED}
     * @param build      {@link AgentRunKind#BUILD}
     * @param openStates QUEUED and RUNNING
     * @return the versions, oldest decision first
     */
    @Query("""
            SELECT p FROM AgentPlan p
            WHERE p.state = :approved
              AND p.versionNumber = (SELECT MAX(newer.versionNumber) FROM AgentPlan newer
                                     WHERE newer.ticketId = p.ticketId)
              AND NOT EXISTS (SELECT r.id FROM AgentRun r WHERE r.planId = p.id AND r.kind = :build)
              AND NOT EXISTS (SELECT r.id FROM AgentRun r WHERE r.ticketId = p.ticketId AND r.state IN :openStates)
            ORDER BY p.decidedAt ASC, p.id ASC
            """)
    List<AgentPlan> findApprovedWithoutBuild(@Param("approved") AgentPlanState approved,
                                             @Param("build") AgentRunKind build,
                                             @Param("openStates") Collection<AgentRunState> openStates);

    /**
     * Lists the plans other tickets of the organization build in a repository now: the plan of an open
     * BUILD run, or of an open pull request, whose fix runs work on the same files.
     *
     * @param organizationId the organization
     * @param ticketId       the ticket to leave out
     * @param repository     the repository as owner/name, compared without case as GitHub does
     * @param build          {@link AgentRunKind#BUILD}
     * @param openStates     QUEUED and RUNNING
     * @param open           {@link AgentPullRequestState#OPEN}
     * @return the plans, oldest first
     */
    @Query("""
            SELECT p FROM AgentPlan p
            WHERE p.organizationId = :organizationId AND p.ticketId <> :ticketId
              AND LOWER(p.repositoryFullName) = LOWER(:repository)
              AND (EXISTS (SELECT r.id FROM AgentRun r
                           WHERE r.planId = p.id AND r.kind = :build AND r.state IN :openStates)
                   OR EXISTS (SELECT pr.id FROM AgentPullRequest pr WHERE pr.planId = p.id AND pr.state = :open))
            ORDER BY p.createdAt ASC, p.id ASC
            """)
    List<AgentPlan> findPlansInBuild(@Param("organizationId") UUID organizationId, @Param("ticketId") UUID ticketId,
                                     @Param("repository") String repository, @Param("build") AgentRunKind build,
                                     @Param("openStates") Collection<AgentRunState> openStates,
                                     @Param("open") AgentPullRequestState open);
}
