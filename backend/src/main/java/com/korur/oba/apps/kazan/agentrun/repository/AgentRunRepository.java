package com.korur.oba.apps.kazan.agentrun.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;

/**
 * Repository interface for AgentRun entity database operations.
 */
@Repository
public interface AgentRunRepository extends JpaRepository<AgentRun, UUID> {

    /**
     * Finds the run that opened one pull request of the organization, through the run the
     * pull request row names, with the pull request's ticket, the person who owned the run's
     * agent when the run was created and the agent's current owner. Both owners are returned
     * because an agent can be given to another owner after its run opened the pull request,
     * and neither of them may approve it alone.
     *
     * The repository is compared ignoring case, as GitHub compares names: the approval list
     * spells it as an administrator typed it, a run records it as GitHub wrote it, and a run
     * missed over a difference in case would let the owner of its agent approve.
     *
     * Native, so a deleted ticket still gives its key and a deleted agent still gives its
     * current owner: deleting either after the pull request was opened does not let that
     * owner approve it.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the run with its ticket and both agent owners; empty when no run of the
     *         organization opened the pull request
     */
    @Query(value = """
            SELECT r.id AS runId,
                   r.agent_user_id AS agentUserId,
                   p.ticket_id AS ticketId,
                   t.key AS ticketKey,
                   r.agent_owner_user_id AS runAgentOwnerUserId,
                   u.agent_owner_user_id AS currentAgentOwnerUserId
            FROM kazan.ticket_agent_pull_requests p
            JOIN kazan.ticket_agent_runs r ON r.id = p.agent_run_id
            JOIN kazan.tickets t ON t.id = p.ticket_id
            JOIN shrine.users u ON u.id = r.agent_user_id
            WHERE p.organization_id = :organizationId
              AND lower(p.repository_full_name) = lower(:repositoryFullName)
              AND p.number = :number
            """, nativeQuery = true)
    Optional<AgentRunOfPullRequestProjection> findRunOfPullRequest(@Param("organizationId") UUID organizationId,
                                                                   @Param("repositoryFullName") String repositoryFullName,
                                                                   @Param("number") int number);
}
