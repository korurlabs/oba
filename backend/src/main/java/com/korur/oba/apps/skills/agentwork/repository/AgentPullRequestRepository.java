package com.korur.oba.apps.skills.agentwork.repository;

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
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;

/**
 * Repository interface for {@link AgentPullRequest} entity database operations.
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
     * Reads a pull request row and locks it until the transaction ends, so two deliveries, or a
     * delivery and the sweeper, never apply their changes to the row at once.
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
     * Reads the row of a pull request, matched as {@link #findIdOf} matches it, with the head and the guard
     * findings Skills recorded for it. It takes no lock, for a caller that only reads.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", in any case
     * @param number             pull request number
     * @return the row, or empty when no agent run opened the pull request
     */
    @Query("""
            SELECT p FROM AgentPullRequest p
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.number = :number
            """)
    Optional<AgentPullRequest> findByRepositoryAndNumber(@Param("organizationId") UUID organizationId,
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
     * Finds the rows in a state whose head is a branch of a repository. GitHub compares repository names
     * ignoring case, so the spelling of the caller does not matter; a branch name is compared exactly, as
     * git tells branches apart by case.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param headBranch         branch the pull request merges from
     * @param open               {@link AgentPullRequestState#OPEN}
     * @return the rows
     */
    @Query("""
            SELECT p FROM AgentPullRequest p
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.headBranch = :headBranch
              AND p.state = :open
            """)
    List<AgentPullRequest> findAllOpenByHead(@Param("organizationId") UUID organizationId,
                                             @Param("repositoryFullName") String repositoryFullName,
                                             @Param("headBranch") String headBranch,
                                             @Param("open") AgentPullRequestState open);

    /**
     * Stamps the time of a push allowance on the open pull requests of a branch, matched as
     * {@link #findAllOpenByHead} matches them. One statement, so a head move that holds the row lock is
     * waited for and never writes an older stamp back over this one.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", in any case
     * @param headBranch         branch the pull request merges from
     * @param open               {@link AgentPullRequestState#OPEN}
     * @param now                the time of the allowance
     * @return the rows stamped
     */
    @Modifying
    @Query("""
            UPDATE AgentPullRequest p SET p.pushAllowedAt = :now, p.updatedAt = :now
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.headBranch = :headBranch
              AND p.state = :open
            """)
    int recordPushAllowance(@Param("organizationId") UUID organizationId,
                            @Param("repositoryFullName") String repositoryFullName,
                            @Param("headBranch") String headBranch,
                            @Param("open") AgentPullRequestState open,
                            @Param("now") Instant now);

    /**
     * Lists the rows in a state, oldest first.
     *
     * @param state OPEN
     * @return the rows
     */
    List<AgentPullRequest> findAllByStateOrderByCreatedAtAsc(AgentPullRequestState state);

    /**
     * Records an ask for the reviewer agent's review of a head on the row of a pull request, matched as
     * {@link #findIdOf} matches it. A second ask for the same head counts up; an ask for another head starts
     * the count again at 1. A pull request no agent run opened has no row and records nothing.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", in any case
     * @param number             pull request number
     * @param headSha            the head the reviewer agent is asked to review
     * @param now                the moment of the ask
     * @return 1 when the row exists, else 0
     */
    @Modifying
    @Query("""
            UPDATE AgentPullRequest p
            SET p.reviewFireCount = CASE WHEN p.reviewFiredHeadSha = :headSha THEN p.reviewFireCount + 1 ELSE 1 END,
                p.reviewFiredHeadSha = :headSha, p.reviewFiredAt = :now, p.updatedAt = :now
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.number = :number
            """)
    int recordReviewAsk(@Param("organizationId") UUID organizationId,
                        @Param("repositoryFullName") String repositoryFullName,
                        @Param("number") int number,
                        @Param("headSha") String headSha,
                        @Param("now") Instant now);

    /**
     * Claims the sweep's ask for the reviewer agent's review of the row's head, counted as
     * {@link #recordReviewAsk} counts it, unless the row changed since it was read: a head that moved, or
     * an ask a delivery or another instance's sweep made meanwhile, keeps its change, so one head is asked
     * for once. A verdict the reviewer agent posted on the head meanwhile also keeps the claim from passing,
     * so a head that got its review is never asked for again.
     *
     * A row the sweep read without any ask is claimed with {@link #claimFirstReviewAsk}, because PostgreSQL
     * cannot type a null bound to this query's moment.
     *
     * @param id      the row
     * @param headSha the head the sweep read and asks a review of
     * @param firedAt the moment of the last ask the sweep read
     * @param now     the moment of the ask
     * @return 1 when the ask is claimed, 0 when the row changed meanwhile or the head has a verdict
     */
    @Modifying
    @Query("""
            UPDATE AgentPullRequest p
            SET p.reviewFireCount = CASE WHEN p.reviewFiredHeadSha = :headSha THEN p.reviewFireCount + 1 ELSE 1 END,
                p.reviewFiredHeadSha = :headSha, p.reviewFiredAt = :now, p.updatedAt = :now
            WHERE p.id = :id
              AND p.headSha = :headSha
              AND p.reviewFiredAt = :firedAt
              AND (p.reviewedHeadSha IS NULL OR p.reviewedHeadSha <> :headSha)
            """)
    int claimReviewAsk(@Param("id") UUID id,
                       @Param("headSha") String headSha,
                       @Param("firedAt") Instant firedAt,
                       @Param("now") Instant now);

    /**
     * Claims the sweep's first ask for the reviewer agent's review of a row nobody asked a review for yet, as
     * {@link #claimReviewAsk} claims a later one: an ask a delivery or another instance's sweep made meanwhile,
     * a head that moved, or a verdict on the head keeps the claim from passing.
     *
     * @param id      the row
     * @param headSha the head the sweep read and asks a review of
     * @param now     the moment of the ask
     * @return 1 when the ask is claimed, 0 when the row changed meanwhile or the head has a verdict
     */
    @Modifying
    @Query("""
            UPDATE AgentPullRequest p
            SET p.reviewFireCount = 1, p.reviewFiredHeadSha = :headSha, p.reviewFiredAt = :now, p.updatedAt = :now
            WHERE p.id = :id
              AND p.headSha = :headSha
              AND p.reviewFiredAt IS NULL
              AND (p.reviewedHeadSha IS NULL OR p.reviewedHeadSha <> :headSha)
            """)
    int claimFirstReviewAsk(@Param("id") UUID id,
                            @Param("headSha") String headSha,
                            @Param("now") Instant now);

    /**
     * Records the head the reviewer agent posted its approval on, on the row of the pull request, matched as
     * {@link #findIdOf} matches it, so the sweep never asks for a review of that head again, and clears the
     * request for changes. It does so only while the row still holds the link the approval read before it was
     * posted: a request for changes written since then stays, and the row keeps its reviewed head. A pull request
     * no agent run opened has no row and records nothing.
     *
     * The link is compared through coalesce with an empty string for none, because PostgreSQL cannot type a
     * bound null. An update that waited for the row lock compares again with the committed link.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", in any case
     * @param number             pull request number
     * @param headSha            the head the verdict was posted on
     * @param earlierLink        the link of the request for changes the approval read, an empty string for none
     * @param now                the moment of the record
     * @return 1 when the row exists and still holds the earlier link, else 0
     */
    @Modifying
    @Query("""
            UPDATE AgentPullRequest p
            SET p.reviewedHeadSha = :headSha, p.changesRequestedUrl = null, p.updatedAt = :now
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.number = :number
              AND coalesce(p.changesRequestedUrl, '') = :earlierLink
            """)
    int recordReviewVerdict(@Param("organizationId") UUID organizationId,
                            @Param("repositoryFullName") String repositoryFullName,
                            @Param("number") int number,
                            @Param("headSha") String headSha,
                            @Param("earlierLink") String earlierLink,
                            @Param("now") Instant now);

    /**
     * Records the reviewer agent's request for changes on the row of the pull request, matched as
     * {@link #findIdOf} matches it: the head it was posted on and its link, over any earlier one. A pull request
     * no agent run opened has no row and records nothing.
     *
     * @param organizationId      organization that owns the GitHub integration
     * @param repositoryFullName  repository as "owner/name", in any case
     * @param number              pull request number
     * @param headSha             the head the verdict was posted on
     * @param changesRequestedUrl GitHub link of the request for changes
     * @param now                 the moment of the record
     * @return 1 when the row exists, else 0
     */
    @Modifying
    @Query("""
            UPDATE AgentPullRequest p
            SET p.reviewedHeadSha = :headSha, p.changesRequestedUrl = :changesRequestedUrl, p.updatedAt = :now
            WHERE p.organizationId = :organizationId
              AND lower(p.repositoryFullName) = lower(:repositoryFullName)
              AND p.number = :number
            """)
    int recordChangesRequest(@Param("organizationId") UUID organizationId,
                             @Param("repositoryFullName") String repositoryFullName,
                             @Param("number") int number,
                             @Param("headSha") String headSha,
                             @Param("changesRequestedUrl") String changesRequestedUrl,
                             @Param("now") Instant now);
}
