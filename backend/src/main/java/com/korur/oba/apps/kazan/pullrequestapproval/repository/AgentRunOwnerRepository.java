package com.korur.oba.apps.kazan.pullrequestapproval.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.projection.PullRequestAgentRunProjection;
import com.korur.oba.apps.kazan.pullrequestapproval.entity.AgentRunOwner;

/**
 * Repository interface for AgentRunOwner entity database operations.
 */
@Repository
public interface AgentRunOwnerRepository extends JpaRepository<AgentRunOwner, UUID>,
        JpaSpecificationExecutor<AgentRunOwner> {

    /**
     * Lists the agent runs of a pull request: the run that opened it and every other run of its ticket. A
     * fix of review comments or of a failed check names no pull request, so the ticket is what ties it to
     * the pull request it pushes to. Every owner is returned because an agent can change hands between the
     * run that opened the pull request and a later run that pushed to it, and none of those owners may
     * approve it alone. The ticket's plan runs and the runs of an earlier pull request of the ticket count
     * as well: a run that never pushed to this pull request only refuses one more person, while a run that
     * did and was left out would let the owner of its agent approve.
     *
     * The repository is compared ignoring case, as GitHub compares names: the approval list spells it as
     * an administrator typed it, a run records it as GitHub wrote it, and a run missed over a difference in
     * case would let the owner of its agent approve.
     *
     * Native, so a deleted ticket still gives its key and a deleted agent still gives its current owner:
     * deleting either after the pull request was opened does not let that owner approve it.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return one row per run with its ticket and both agent owners, oldest run first; empty when no run of
     *         the organization opened the pull request
     */
    @Query(value = """
            SELECT p.ticket_id AS ticketId,
                   t.key AS ticketKey,
                   r.agent_owner_user_id AS runAgentOwnerUserId,
                   u.agent_owner_user_id AS currentAgentOwnerUserId
            FROM kazan.agent_run_owners p
            JOIN kazan.tickets t ON t.id = p.ticket_id
            JOIN kazan.agent_run_owners r ON r.ticket_id = p.ticket_id
            JOIN shrine.users u ON u.id = r.agent_user_id
            WHERE p.organization_id = :organizationId
              AND lower(p.repository_full_name) = lower(:repositoryFullName)
              AND p.pr_number = :number
            ORDER BY r.created_at, r.id
            """, nativeQuery = true)
    List<PullRequestAgentRunProjection> findRunsOfPullRequest(@Param("organizationId") UUID organizationId,
                                                              @Param("repositoryFullName") String repositoryFullName,
                                                              @Param("number") int number);

    /**
     * Records a new agent run, unless it was recorded before. A concurrent insert of the same run waits
     * for the other transaction and then records nothing.
     *
     * @param agentRunId       the run in agent work
     * @param organizationId   organization of the run
     * @param ticketId         the run's ticket
     * @param agentUserId      the agent that does the run
     * @param agentOwnerUserId the person who owned the agent when the run was created
     * @return 1 when the run was recorded now, 0 when it was recorded before
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.agent_run_owners
                (id, agent_run_id, organization_id, ticket_id, agent_user_id, agent_owner_user_id, created_at,
                 updated_at)
            VALUES (gen_random_uuid(), :agentRunId, :organizationId, :ticketId, :agentUserId, :agentOwnerUserId,
                    now(), now())
            ON CONFLICT ON CONSTRAINT agent_run_owners_agent_run_id_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("agentRunId") UUID agentRunId,
                       @Param("organizationId") UUID organizationId,
                       @Param("ticketId") UUID ticketId,
                       @Param("agentUserId") UUID agentUserId,
                       @Param("agentOwnerUserId") UUID agentOwnerUserId);

    /**
     * Records the pull request a run opened on the run's row, and records the run as well when it is not
     * recorded yet. The run's ticket, agent and owner of a recorded run are kept.
     *
     * @param agentRunId         the run that opened the pull request
     * @param repositoryFullName repository as "owner/name", as GitHub spelled it
     * @param number             pull request number
     * @param organizationId     organization of the run
     * @param ticketId           the run's ticket
     * @param agentUserId        the agent that did the run
     * @param agentOwnerUserId   the person who owned the agent when the run was created
     * @return 1, the row that holds the pull request
     */
    @Modifying
    @Query(value = """
            INSERT INTO kazan.agent_run_owners
                (id, agent_run_id, repository_full_name, pr_number, organization_id, ticket_id, agent_user_id,
                 agent_owner_user_id, created_at, updated_at)
            VALUES (gen_random_uuid(), :agentRunId, :repositoryFullName, :number, :organizationId, :ticketId,
                    :agentUserId, :agentOwnerUserId, now(), now())
            ON CONFLICT ON CONSTRAINT agent_run_owners_agent_run_id_uk DO UPDATE
                SET repository_full_name = EXCLUDED.repository_full_name,
                    pr_number = EXCLUDED.pr_number,
                    updated_at = now()
            """, nativeQuery = true)
    int upsertPullRequest(@Param("agentRunId") UUID agentRunId,
                          @Param("repositoryFullName") String repositoryFullName,
                          @Param("number") int number,
                          @Param("organizationId") UUID organizationId,
                          @Param("ticketId") UUID ticketId,
                          @Param("agentUserId") UUID agentUserId,
                          @Param("agentOwnerUserId") UUID agentOwnerUserId);
}
