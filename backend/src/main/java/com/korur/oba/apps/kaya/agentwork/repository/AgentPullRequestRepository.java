package com.korur.oba.apps.kaya.agentwork.repository;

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
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;

/**
 * Repository interface for AgentPullRequest entity database operations.
 */
@Repository
public interface AgentPullRequestRepository extends JpaRepository<AgentPullRequest, UUID> {

    /**
     * @param ticketIds the tickets
     * @return every pull request of the tickets, in no set order
     */
    List<AgentPullRequest> findAllByTicketIdIn(Collection<UUID> ticketIds);

    /**
     * @param ticketId the ticket
     * @param state    the pull request state
     * @return the ticket's pull request in the state; a ticket has at most one OPEN pull request
     */
    Optional<AgentPullRequest> findFirstByTicketIdAndState(UUID ticketId, AgentPullRequestState state);

    /**
     * @param ticketId the ticket
     * @return the ticket's newest pull request in any state, or empty when no run opened one
     */
    Optional<AgentPullRequest> findFirstByTicketIdOrderByCreatedAtDesc(UUID ticketId);

    /**
     * Gives the ticket's open pull request its CI fix rounds back, so a person's retry of a CI fix run
     * is not refused by the rounds the failed runs used.
     *
     * @param ticketId the ticket
     * @param open     {@link AgentPullRequestState#OPEN}
     * @param now      the moment of the change
     * @return the number of pull requests changed, 0 or 1
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE AgentPullRequest p SET p.ciRoundsUsed = 0, p.updatedAt = :now
            WHERE p.ticketId = :ticketId AND p.state = :open
            """)
    int resetCiRounds(@Param("ticketId") UUID ticketId, @Param("open") AgentPullRequestState open,
                      @Param("now") Instant now);

    /**
     * Reads a pull request row and locks it until the transaction ends, so two deliveries, a
     * delivery and the sweeper, or a release never apply their changes to the row at once.
     *
     * @param id the row
     * @return the locked row, or empty when it does not exist
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM AgentPullRequest p WHERE p.id = :id")
    Optional<AgentPullRequest> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Finds the row of a pull request. GitHub compares repository names ignoring case, so the
     * spelling of the delivery does not matter.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the row's ID, or empty when no agent run opened the pull request
     */
    @Query("""
            SELECT p.id FROM AgentPullRequest p
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.number = :number
            """)
    Optional<UUID> findIdOf(@Param("organizationId") UUID organizationId,
                            @Param("repositoryFullName") String repositoryFullName,
                            @Param("number") int number);

    /**
     * Finds the rows of the pull requests in a state whose head is a commit.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param headSha            the head commit
     * @param state              OPEN
     * @return the rows' IDs
     */
    @Query("""
            SELECT p.id FROM AgentPullRequest p
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND lower(p.headSha) = lower(:headSha)
              AND p.state = :state
            """)
    List<UUID> findIdsByHead(@Param("organizationId") UUID organizationId,
                             @Param("repositoryFullName") String repositoryFullName,
                             @Param("headSha") String headSha,
                             @Param("state") AgentPullRequestState state);

    /**
     * Lists the rows in a state, oldest first.
     *
     * @param state OPEN
     * @return the rows
     */
    List<AgentPullRequest> findAllByStateOrderByCreatedAtAsc(AgentPullRequestState state);
}
