package com.korur.oba.apps.skills.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

/**
 * Repository interface for {@link AgentPlanVersion} entity database operations.
 */
@Repository
public interface AgentPlanVersionRepository extends JpaRepository<AgentPlanVersion, UUID> {

    /**
     * @param runId the plan run
     * @return whether the run stored a plan version
     */
    boolean existsByRunId(UUID runId);

    /**
     * @param planVersionId the Skills plan version
     * @return the agent's row of that version
     */
    Optional<AgentPlanVersion> findByPlanVersionId(UUID planVersionId);

    /**
     * @param ticketId the ticket
     * @return every plan version of the ticket, oldest first
     */
    List<AgentPlanVersion> findAllByTicketIdOrderByVersionNumberAsc(UUID ticketId);

    /**
     * Lists the approved versions whose BUILD run was never queued: each is the latest version of its
     * ticket's plan and that plan is APPROVED, it has no BUILD run of its own, and its ticket has no open
     * run, whose end would queue it.
     *
     * @param approved   {@link PlanReviewState#APPROVED}
     * @param build      {@link AgentRunKind#BUILD}
     * @param openStates QUEUED and RUNNING
     * @return the versions, oldest first
     */
    @Query("""
            SELECT v FROM AgentPlanVersion v JOIN Plan p ON p.id = v.planId
            WHERE p.reviewState = :approved AND p.latestVersionNumber = v.versionNumber
              AND NOT EXISTS (SELECT r.id FROM AgentRun r WHERE r.planId = v.id AND r.kind = :build)
              AND NOT EXISTS (SELECT r.id FROM AgentRun r WHERE r.ticketId = v.ticketId AND r.state IN :openStates)
            ORDER BY v.createdAt ASC, v.id ASC
            """)
    List<AgentPlanVersion> findApprovedWithoutBuild(@Param("approved") PlanReviewState approved,
                                                    @Param("build") AgentRunKind build,
                                                    @Param("openStates") Collection<AgentRunState> openStates);

    /**
     * Lists the versions that wait for a person's decision, for the morning reminder: each is the latest version
     * of its ticket's plan, that plan is OPEN, and its ticket has no open run, which would still change the plan
     * or end the wait itself.
     *
     * @param open       {@link PlanReviewState#OPEN}
     * @param openStates QUEUED and RUNNING
     * @return the versions, oldest first, so the plan that waited longest is named first
     */
    @Query("""
            SELECT v FROM AgentPlanVersion v JOIN Plan p ON p.id = v.planId
            WHERE p.reviewState = :open AND p.latestVersionNumber = v.versionNumber
              AND NOT EXISTS (SELECT r.id FROM AgentRun r WHERE r.ticketId = v.ticketId AND r.state IN :openStates)
            ORDER BY v.createdAt ASC, v.id ASC
            """)
    List<AgentPlanVersion> findWaitingForDecision(@Param("open") PlanReviewState open,
                                                  @Param("openStates") Collection<AgentRunState> openStates);

    /**
     * Lists the plan versions other tickets of the organization build in a repository now: the version of
     * an open BUILD run, or of an open pull request, whose fix runs work on the same files.
     *
     * @param organizationId the organization
     * @param ticketId       the ticket to leave out
     * @param repository     the repository as owner/name, compared without case as GitHub does
     * @param build          {@link AgentRunKind#BUILD}
     * @param openStates     QUEUED and RUNNING
     * @param open           {@link AgentPullRequestState#OPEN}
     * @return the versions, oldest first
     */
    @Query("""
            SELECT v FROM AgentPlanVersion v
            WHERE v.organizationId = :organizationId AND v.ticketId <> :ticketId
              AND LOWER(v.repositoryFullName) = LOWER(:repository)
              AND (EXISTS (SELECT r.id FROM AgentRun r
                           WHERE r.planId = v.id AND r.kind = :build AND r.state IN :openStates)
                   OR EXISTS (SELECT pr.id FROM AgentPullRequest pr WHERE pr.planId = v.id AND pr.state = :open))
            ORDER BY v.createdAt ASC, v.id ASC
            """)
    List<AgentPlanVersion> findPlansInBuild(@Param("organizationId") UUID organizationId,
                                            @Param("ticketId") UUID ticketId,
                                            @Param("repository") String repository,
                                            @Param("build") AgentRunKind build,
                                            @Param("openStates") Collection<AgentRunState> openStates,
                                            @Param("open") AgentPullRequestState open);
}
