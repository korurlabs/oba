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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPullRequestState;

/**
 * Repository interface for AgentPullRequest entity database operations.
 */
@Repository
public interface AgentPullRequestRepository extends JpaRepository<AgentPullRequest, UUID> {

    /**
     * @param ticketId the ticket
     * @param state    the pull request state
     * @return the ticket's pull request in the state; a ticket has at most one OPEN pull request
     */
    Optional<AgentPullRequest> findFirstByTicketIdAndState(UUID ticketId, AgentPullRequestState state);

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
}
