package com.korur.oba.apps.skills.plan.repository;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

@Repository
public interface PlanRepository extends JpaRepository<Plan, UUID>, JpaSpecificationExecutor<Plan> {

    Optional<Plan> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndPackId(UUID organizationId, UUID packId);

    /** The SPEC plan of a repository path; the partial unique index allows at most one. */
    Optional<Plan> findByRepositoryIdAndKindAndPath(UUID repositoryId, PlanKind kind, String path);

    /** The SESSION plan of a session; the partial unique index allows at most one. */
    Optional<Plan> findBySessionIdAndKind(UUID sessionId, PlanKind kind);

    /** The AGENT plan of a ticket; the unique index allows at most one. */
    Optional<Plan> findByOrganizationIdAndTicketIdAndKind(UUID organizationId, UUID ticketId, PlanKind kind);

    /**
     * Loads a plan of the organization with a row lock held until the transaction ends, so a new
     * version and a decision on the plan run one after the other and a decision never lands on a
     * version that was just replaced.
     *
     * @param id             the plan id
     * @param organizationId the organization the plan must belong to
     * @return the locked plan, or empty when the organization has no such plan
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Plan p WHERE p.id = :id AND p.organizationId = :organizationId")
    Optional<Plan> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * The agents that wrote a version of an AGENT plan, whose owners may read it and give feedback on it. Empty
     * for the other kinds.
     *
     * @param planId the plan id
     * @return the agents' user ids, each once
     */
    @Query("SELECT DISTINCT v.agentUserId FROM AgentPlanVersion v WHERE v.planId = :planId")
    List<UUID> findAgentUserIdsOfPlan(@Param("planId") UUID planId);

    /**
     * The plans of a user whose latest version came from a session and that hold feedback no
     * session has received yet: the plans whose feedback the user's CLI may deliver. Plans of the
     * excluded kind are left out whatever their session: an AGENT plan's feedback reaches its agent
     * only through the brief of the run it queues, never a session that merely shares the user.
     */
    @Query("""
            SELECT p FROM Plan p
            WHERE p.organizationId = :organizationId AND p.userId = :userId AND p.latestSessionId IS NOT NULL
              AND p.kind <> :excludedKind
              AND EXISTS (SELECT f.id FROM PlanFeedback f WHERE f.planId = p.id AND f.deliveredAt IS NULL)
            """)
    List<Plan> findWithPendingFeedback(@Param("organizationId") UUID organizationId, @Param("userId") UUID userId,
            @Param("excludedKind") PlanKind excludedKind);

    /**
     * The plans of a user whose latest version came from the given session: the plans that session waits on for a
     * verdict. Plans of the excluded kind are left out: an {@link PlanKind#AGENT} plan is decided in Skills only, never
     * from the session of its run. The order comes from
     * {@link com.korur.oba.apps.skills.plan.dto.request.PlanSessionPlansQueryRequest}, the plan changed last first.
     *
     * @param organizationId  the organization of the session
     * @param userId          the user of the session
     * @param latestSessionId the session's row id
     * @param excludedKind    the kind to leave out
     * @param sort            the order of the plans
     * @return the plans, in the given order
     */
    @Query("""
            SELECT p FROM Plan p
            WHERE p.organizationId = :organizationId AND p.userId = :userId AND p.latestSessionId = :latestSessionId
              AND p.kind <> :excludedKind
            """)
    List<Plan> findWrittenLastBySession(@Param("organizationId") UUID organizationId, @Param("userId") UUID userId,
            @Param("latestSessionId") UUID latestSessionId, @Param("excludedKind") PlanKind excludedKind, Sort sort);

    /**
     * Loads the plans in the given review state whose latest version came from the given session, leaving out
     * the excluded kind, each with a row lock held until the transaction ends. A decision given at the same
     * moment holds the same lock; PostgreSQL reads the review state again once that decision commits, so a
     * plan it just decided is not returned. The plans are locked in id order, as the acknowledgement of
     * delivered feedback locks them.
     *
     * @param latestSessionId the session's row id
     * @param reviewState     the review state the plans must still have
     * @param excludedKind    the kind to leave out
     * @return the locked plans, in id order
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p FROM Plan p
            WHERE p.latestSessionId = :latestSessionId AND p.reviewState = :reviewState AND p.kind <> :excludedKind
            ORDER BY p.id
            """)
    List<Plan> findWrittenLastBySessionInStateForUpdate(@Param("latestSessionId") UUID latestSessionId,
            @Param("reviewState") PlanReviewState reviewState, @Param("excludedKind") PlanKind excludedKind);
}
