package com.korur.oba.apps.skills.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;

/**
 * Repository interface for AgentRun entity database operations.
 *
 * Every change of a run's state is a conditional update that names the states it leaves, so two
 * transitions that race (a start and a cancel, two starts) cannot both apply and a stale entity
 * never writes an old state back.
 */
@Repository
public interface AgentRunRepository extends JpaRepository<AgentRun, UUID>, JpaSpecificationExecutor<AgentRun> {

    /**
     * Finds every run of one pull request of the organization, with the pull request's ticket, the
     * person who owned the run's agent when the run was created and the agent's current owner. A run
     * of the pull request is the run the pull request row names, which opened it, and every other run
     * of its ticket: a fix of review comments or of a failed check names no pull request, so the
     * ticket is what ties it to the pull request it pushes to. Every owner is returned because an
     * agent can change hands between the run that opened the pull request and a later run that
     * pushed to it, and none of those owners may approve it alone. The ticket's plan runs and the
     * runs of an earlier pull request of the ticket count as well: a run that never pushed to this
     * pull request only refuses one more person, while a run that did and was left out would let
     * the owner of its agent approve.
     *
     * The repository is compared ignoring case, as GitHub compares names: the approval list
     * spells it as an administrator typed it, a run records it as GitHub wrote it, and a run
     * missed over a difference in case would let the owner of its agent approve.
     *
     * The query is native, so a deleted agent still gives its current owner: deleting the agent
     * after the pull request was opened does not let that owner approve it. Runs and pull requests
     * keep their ticket's id after the ticket is deleted, so a deleted ticket changes nothing here.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return one row per run with its ticket and both agent owners, oldest run first; empty when no
     *         run of the organization opened the pull request
     */
    @Query(value = """
            SELECT r.id AS runId,
                   r.agent_user_id AS agentUserId,
                   p.ticket_id AS ticketId,
                   r.agent_owner_user_id AS runAgentOwnerUserId,
                   u.agent_owner_user_id AS currentAgentOwnerUserId
            FROM skills.agent_pull_requests p
            JOIN skills.agent_runs r ON r.id = p.agent_run_id OR r.ticket_id = p.ticket_id
            JOIN shrine.users u ON u.id = r.agent_user_id
            WHERE p.organization_id = :organizationId
              AND lower(p.repository_full_name) = lower(:repositoryFullName)
              AND p.number = :number
            ORDER BY r.created_at, r.id
            """, nativeQuery = true)
    List<AgentRunOfPullRequestProjection> findRunsOfPullRequest(@Param("organizationId") UUID organizationId,
                                                                @Param("repositoryFullName") String repositoryFullName,
                                                                @Param("number") int number);

    /**
     * @param organizationId the organization
     * @param id             the run
     * @return the run of the organization
     */
    Optional<AgentRun> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * @param ticketId the ticket
     * @param states   the states that count, QUEUED and RUNNING for an open run
     * @return whether a run of the ticket is in one of the states
     */
    boolean existsByTicketIdAndStateIn(UUID ticketId, Collection<AgentRunState> states);

    /**
     * Finds the runs of a ticket in some states. The query is written out because a derived one turns a null
     * ticket into IS NULL, which would match the duty runs of every organization; here a null finds nothing.
     *
     * @param ticketId the ticket
     * @param states   the states that count, QUEUED and RUNNING for an open run
     * @return the runs of the ticket in one of the states
     */
    @Query("SELECT r FROM AgentRun r WHERE r.ticketId = :ticketId AND r.state IN :states")
    List<AgentRun> findAllByTicketIdAndStateIn(@Param("ticketId") UUID ticketId,
                                               @Param("states") Collection<AgentRunState> states);

    /**
     * Purpose:
     * Finds the runs of a duty of the organization in some states.
     *
     * Bigger picture:
     * The query is written out because a derived one turns a null duty into IS NULL, which would match the ticket
     * runs of the organization; here a null finds nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization of the duty
     * @param dutyId         the duty
     * @param states         the states that count, QUEUED and RUNNING for an open run
     * @return the runs of the duty in one of the states
     */
    @Query("""
            SELECT r FROM AgentRun r
            WHERE r.organizationId = :organizationId AND r.dutyId = :dutyId AND r.state IN :states
            """)
    List<AgentRun> findAllByOrganizationIdAndDutyIdAndStateIn(@Param("organizationId") UUID organizationId,
                                                              @Param("dutyId") UUID dutyId,
                                                              @Param("states") Collection<AgentRunState> states);

    /**
     * Purpose:
     * Finds the standing duty that started the work on a ticket of the organization.
     *
     * Bigger picture:
     * Only the plan run a duty started names that duty. A later plan run and the build run of the ticket do not, so
     * every run of the ticket is searched and the oldest one that names a duty answers. The query is written out
     * because a derived one turns a null ticket into IS NULL; here a null finds nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization of the runs
     * @param ticketId       the ticket
     * @return the id of the duty, empty when no duty started a run of the ticket
     */
    @Query("""
            SELECT r.startedByDutyId FROM AgentRun r
            WHERE r.organizationId = :organizationId AND r.ticketId = :ticketId AND r.startedByDutyId IS NOT NULL
            ORDER BY r.createdAt ASC, r.id ASC LIMIT 1
            """)
    Optional<UUID> findStartingDutyId(@Param("organizationId") UUID organizationId,
                                      @Param("ticketId") UUID ticketId);

    /**
     * Purpose:
     * Counts the runs a standing duty of the organization started since a moment, in any state.
     *
     * Bigger picture:
     * The count limits how many tickets a duty may start in a window. It is only right while the caller holds the
     * lock on the duty: without it, two starts at once both read the same count and pass the limit together. The
     * query is written out because a derived one turns a null duty into IS NULL, which would count every run of the
     * organization that no duty started; here a null counts nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization of the runs
     * @param dutyId         the duty that started the runs
     * @param since          the start of the window; a run created at exactly this moment does not count
     * @return the number of runs
     */
    @Query("""
            SELECT count(r) FROM AgentRun r
            WHERE r.organizationId = :organizationId AND r.startedByDutyId = :dutyId AND r.createdAt > :since
            """)
    long countStartedByDutySince(@Param("organizationId") UUID organizationId, @Param("dutyId") UUID dutyId,
                                 @Param("since") Instant since);

    /**
     * Purpose:
     * Counts the runs that work for a standing duty of the organization, created at or after a moment, in any state.
     *
     * Bigger picture:
     * The count limits how many runs a duty gets on one day, so a run at the first moment of the day belongs to that
     * day. A plan run of a ticket the duty started works for the ticket and is left out;
     * {@link #countStartedByDutySince} counts those. The query is written out because a derived one turns a null duty
     * into IS NULL, which would count every ticket run of the organization; here a null counts nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the organization of the runs
     * @param dutyId         the duty the runs work for
     * @param since          the start of the day; a run created at exactly this moment counts
     * @return the number of runs
     */
    @Query("""
            SELECT count(r) FROM AgentRun r
            WHERE r.organizationId = :organizationId AND r.dutyId = :dutyId AND r.createdAt >= :since
            """)
    long countRunsOfDutySince(@Param("organizationId") UUID organizationId, @Param("dutyId") UUID dutyId,
                              @Param("since") Instant since);

    /**
     * Purpose:
     * Counts the runs that work for a standing duty of the organization, created within a period, in any state.
     *
     * Bigger picture:
     * The count tells whether a duty had a run on one day. The end is left out so that a run at the first moment of
     * the next day belongs to that next day only. Every state counts, because a run that failed or was cancelled is
     * still a run of that day. A plan run of a ticket the duty started works for the ticket and is left out, as in
     * {@link #countRunsOfDutySince}. The query is written out because a derived one turns a null duty into IS NULL,
     * which would count every ticket run of the organization; here a null counts nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param organizationId the organization of the runs
     * @param dutyId         the duty the runs work for
     * @param from           the start of the period; a run created at exactly this moment counts
     * @param until          the end of the period; a run created at exactly this moment does not count
     * @return the number of runs
     */
    @Query("""
            SELECT count(r) FROM AgentRun r
            WHERE r.organizationId = :organizationId AND r.dutyId = :dutyId
              AND r.createdAt >= :from AND r.createdAt < :until
            """)
    long countRunsOfDutyBetween(@Param("organizationId") UUID organizationId, @Param("dutyId") UUID dutyId,
                                @Param("from") Instant from, @Param("until") Instant until);

    /**
     * Counts the runs of one kind a ticket created since a moment, in any state.
     *
     * @param ticketId the ticket
     * @param kind     the run kind
     * @param since    the start of the window
     * @return the number of runs
     */
    long countByTicketIdAndKindAndCreatedAtAfter(UUID ticketId, AgentRunKind kind, Instant since);

    /**
     * @param ticketId the ticket
     * @param kind     the run kind
     * @param since    the start of the window
     * @return the oldest run of the kind the ticket created since the moment, which leaves the
     *         window first
     */
    Optional<AgentRun> findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(UUID ticketId,
                                                                                       AgentRunKind kind,
                                                                                       Instant since);

    /**
     * Serialises the fires of one agent until the caller's transaction ends, so two fires at once
     * cannot both find a free slot and pass the agent's limit.
     *
     * @param lockKey the key of the lock, derived from the agent's id
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS fire_lock",
            nativeQuery = true)
    long lockFires(@Param("lockKey") String lockKey);

    /**
     * Counts the runs of an agent that hold a session or will soon: RUNNING runs, and QUEUED runs
     * that were fired, or are being fired, and are waiting for their session to start them.
     *
     * @param agentUserId the agent
     * @param running     {@link AgentRunState#RUNNING}
     * @param queued      {@link AgentRunState#QUEUED}
     * @param fired       {@link RoutineFireStatus#FIRED}
     * @return the number of busy runs
     */
    @Query("""
            SELECT count(r) FROM AgentRun r
            WHERE r.agentUserId = :agentUserId
              AND (r.state = :running
                   OR (r.state = :queued AND r.firedAt IS NOT NULL
                       AND (r.fireStatus IS NULL OR r.fireStatus = :fired)))
            """)
    long countBusy(@Param("agentUserId") UUID agentUserId, @Param("running") AgentRunState running,
                   @Param("queued") AgentRunState queued, @Param("fired") RoutineFireStatus fired);

    /**
     * @param agentUserId the agent
     * @param since       the start of the window
     * @return the number of the agent's runs last fired since the moment
     */
    long countByAgentUserIdAndFiredAtAfter(UUID agentUserId, Instant since);

    /**
     * Finds the QUEUED runs of an agent that were never fired and wait for nothing, oldest first.
     *
     * @param organizationId the organization
     * @param agentUserId    the agent
     * @param queued         {@link AgentRunState#QUEUED}
     * @return the runs
     */
    @Query("""
            SELECT r FROM AgentRun r
            WHERE r.organizationId = :organizationId AND r.agentUserId = :agentUserId AND r.state = :queued
              AND r.firedAt IS NULL AND r.waitingForTicketId IS NULL
            ORDER BY r.createdAt ASC, r.id ASC
            """)
    List<AgentRun> findUnfiredQueued(@Param("organizationId") UUID organizationId,
                                     @Param("agentUserId") UUID agentUserId,
                                     @Param("queued") AgentRunState queued);

    /**
     * Claims a QUEUED run that was never fired for its first fire.
     *
     * @param id     the run
     * @param queued {@link AgentRunState#QUEUED}
     * @param now    the moment of the fire
     * @return 1 when the run was claimed, 0 when it left QUEUED or was fired in the meantime
     */
    @Modifying
    @Query("""
            UPDATE AgentRun r SET r.firedAt = :now, r.fireCount = r.fireCount + 1, r.fireStatus = NULL,
                                  r.updatedAt = :now
            WHERE r.id = :id AND r.state = :queued AND r.firedAt IS NULL
            """)
    int claimForFire(@Param("id") UUID id, @Param("queued") AgentRunState queued, @Param("now") Instant now);

    /**
     * Records the vendor's answer to a fire. A session URL the run already holds, from its start,
     * is kept. The session id is the one only session that may start the run, so a refire that started
     * a new session replaces it, and a refire that started none keeps the one an earlier fire started.
     *
     * @param id         the run
     * @param status     the answer
     * @param sessionId  the id of the session the vendor started, or null
     * @param sessionUrl the session the vendor named, or null
     * @param now        the moment of the record
     * @return 1 when the run exists
     */
    @Modifying
    @Query("""
            UPDATE AgentRun r SET r.fireStatus = :status, r.sessionUrl = COALESCE(r.sessionUrl, :sessionUrl),
                                  r.firedSessionId = COALESCE(:sessionId, r.firedSessionId), r.updatedAt = :now
            WHERE r.id = :id
            """)
    int recordFire(@Param("id") UUID id, @Param("status") RoutineFireStatus status,
                   @Param("sessionId") String sessionId, @Param("sessionUrl") String sessionUrl,
                   @Param("now") Instant now);

    /**
     * Moves a run from QUEUED to RUNNING with what its session reported and the ticket text its
     * brief serves. Of two starts that race, only the first finds the run QUEUED. A session that
     * reports no URL keeps the one its fire returned.
     *
     * @return 1 when the run started, 0 when it was no longer QUEUED
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentRun r SET r.state = :running, r.startedAt = :now, r.deadlineAt = :deadline,
                                  r.sessionId = :sessionId, r.sessionUrl = COALESCE(:sessionUrl, r.sessionUrl),
                                  r.servedTitle = :servedTitle, r.servedDescription = :servedDescription,
                                  r.servedSha256 = :servedSha256, r.releaseNumber = :releaseNumber,
                                  r.updatedAt = :now
            WHERE r.id = :id AND r.state = :queued
            """)
    int start(@Param("id") UUID id, @Param("queued") AgentRunState queued, @Param("running") AgentRunState running,
              @Param("now") Instant now, @Param("deadline") Instant deadline, @Param("sessionId") String sessionId,
              @Param("sessionUrl") String sessionUrl, @Param("servedTitle") String servedTitle,
              @Param("servedDescription") String servedDescription, @Param("servedSha256") String servedSha256,
              @Param("releaseNumber") Integer releaseNumber);

    /**
     * Ends an open run as CANCELLED, FAILED or TIMED_OUT with its reason.
     *
     * @param id         the run
     * @param state      the end state
     * @param reason     the reason code
     * @param detail     the detail, or null
     * @param openStates QUEUED and RUNNING
     * @param now        the moment the run ends
     * @return 1 when the run ended now, 0 when it had ended before
     */
    @Modifying
    @Query("""
            UPDATE AgentRun r SET r.state = :state, r.finishedAt = :now, r.failureReason = :reason,
                                  r.failureDetail = :detail, r.updatedAt = :now
            WHERE r.id = :id AND r.state IN :openStates
            """)
    int end(@Param("id") UUID id, @Param("state") AgentRunState state, @Param("reason") String reason,
            @Param("detail") String detail, @Param("openStates") Collection<AgentRunState> openStates,
            @Param("now") Instant now);

    /**
     * Ends a run as {@link #end} does and clears the persistence context, so a caller that answers with
     * the run reads its end state. Only for a call that changes no other entity before it, because the
     * clear drops unflushed changes of loaded entities after flushing them.
     *
     * @param id         the run
     * @param state      the end state
     * @param reason     the reason code, or null
     * @param detail     the detail, or null
     * @param fromStates the states the run may end from
     * @param now        the moment the run ends
     * @return 1 when the run ended now, 0 when it was in none of the states
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentRun r SET r.state = :state, r.finishedAt = :now, r.failureReason = :reason,
                                  r.failureDetail = :detail, r.updatedAt = :now
            WHERE r.id = :id AND r.state IN :fromStates
            """)
    int endAndClear(@Param("id") UUID id, @Param("state") AgentRunState state, @Param("reason") String reason,
                    @Param("detail") String detail, @Param("fromStates") Collection<AgentRunState> fromStates,
                    @Param("now") Instant now);

    /**
     * @param agentUserId the agent
     * @param state       the state to count
     * @return the agent's runs in the state, in every organization
     */
    long countByAgentUserIdAndState(UUID agentUserId, AgentRunState state);

    /**
     * Finds the agent's oldest run on a ticket that a session may start: QUEUED, not waiting for another
     * ticket's pull request and not a duty run. It leaves duty runs out by their kind and not by a missing
     * ticket, because a run whose ticket was removed names no ticket either.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the agent's organization
     * @param agentUserId    the agent
     * @param state          {@link AgentRunState#QUEUED}
     * @param kind           the kind to leave out, {@link AgentRunKind#DUTY}
     * @return the oldest such run, or empty when none waits
     */
    Optional<AgentRun> findFirstByOrganizationIdAndAgentUserIdAndStateAndKindNotAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
            UUID organizationId, UUID agentUserId, AgentRunState state, AgentRunKind kind);

    /**
     * Purpose:
     * Finds the agent's oldest run of one kind in one state.
     *
     * Bigger picture:
     * Gives a session the duty run it may start. A duty run never waits for another ticket's pull request, so
     * the query does not look at that wait.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param organizationId the agent's organization
     * @param agentUserId    the agent
     * @param state          the state of the run
     * @param kind           the kind of the run
     * @return the oldest such run, or empty when there is none
     */
    Optional<AgentRun> findFirstByOrganizationIdAndAgentUserIdAndStateAndKindOrderByCreatedAtAsc(
            UUID organizationId, UUID agentUserId, AgentRunState state, AgentRunKind kind);

    /**
     * Finds the agent's runs in one state that a given session on the web started.
     *
     * @param organizationId the organization of the runs
     * @param agentUserId    the agent that started the runs
     * @param sessionId      the id of the session on the web the start reported
     * @param state          the state of the runs
     * @return the runs, in no set order
     */
    List<AgentRun> findAllByOrganizationIdAndAgentUserIdAndSessionIdAndState(UUID organizationId, UUID agentUserId,
            String sessionId, AgentRunState state);

    /**
     * Finds the agent's runs in one state; while the state is RUNNING, at most as many as the agent may run
     * at once.
     *
     * @param organizationId the organization of the runs
     * @param agentUserId    the agent of the runs
     * @param state          the state of the runs
     * @return the runs, in no set order
     */
    List<AgentRun> findAllByOrganizationIdAndAgentUserIdAndState(UUID organizationId, UUID agentUserId,
            AgentRunState state);

    /**
     * @param ticketId the ticket
     * @return the ticket's newest run, or empty when it never had one
     */
    Optional<AgentRun> findFirstByTicketIdOrderByCreatedAtDesc(UUID ticketId);

    /**
     * @param ticketId the ticket
     * @return every run of the ticket, newest first
     */
    List<AgentRun> findAllByTicketIdOrderByCreatedAtDesc(UUID ticketId);

    /**
     * Reads a run's state from the database, never from the persistence context, so a caller that loaded
     * the run earlier in its transaction sees an end another transaction committed since.
     *
     * @param id the run
     * @return the run's stored state, or empty when the run is gone
     */
    @Query("SELECT r.state FROM AgentRun r WHERE r.id = :id")
    Optional<AgentRunState> findStateById(@Param("id") UUID id);

    /**
     * Purpose:
     * Locks the row of a run of the organization until the transaction ends, and reads only its id.
     *
     * Bigger picture:
     * While the row is locked, no other transaction can end the run. No run is loaded, so a run that is already
     * loaded keeps its old values; {@link #findStateById} reads the newest state. A run of another organization is
     * not found, the same as an unknown id, so its existence does not leak.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param id             the run id
     * @param organizationId the organization of the run
     * @return the id of the locked run, empty when the organization has no run with that id
     */
    @Query(value = """
            SELECT id FROM skills.agent_runs
            WHERE id = :id AND organization_id = :organizationId
            FOR UPDATE
            """, nativeQuery = true)
    Optional<UUID> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /**
     * Lists the runs in a state that were fired before a moment, for the sweeper that refires a run
     * whose session never started it and ends one that was fired too often.
     *
     * @param state  QUEUED
     * @param before the moment
     * @return the runs, oldest fire first
     */
    List<AgentRun> findAllByStateAndFiredAtBeforeOrderByFiredAtAsc(AgentRunState state, Instant before);

    /**
     * Lists the runs in a state whose deadline passed.
     *
     * @param state  RUNNING
     * @param before the moment
     * @return the runs
     */
    List<AgentRun> findAllByStateAndDeadlineAtBefore(AgentRunState state, Instant before);

    /**
     * Lists every run in one of the states.
     *
     * @param states QUEUED and RUNNING
     * @return the runs
     */
    List<AgentRun> findAllByStateIn(Collection<AgentRunState> states);

    /**
     * Lists the runs in a state that wait for no fire and no other ticket, for the sweeper that
     * fires them once their agent has room again.
     *
     * @param state QUEUED
     * @return the runs
     */
    List<AgentRun> findAllByStateAndFiredAtIsNullAndWaitingForTicketIdIsNull(AgentRunState state);

    /**
     * Lists the runs in a state that wait for the pull request of another ticket.
     *
     * @param waitingForTicketId the ticket they wait for
     * @param state              QUEUED
     * @return the runs
     */
    List<AgentRun> findAllByWaitingForTicketIdAndState(UUID waitingForTicketId, AgentRunState state);

    /**
     * Tells whether a ticket created a run of a kind after a moment, in any state.
     *
     * @param ticketId the ticket
     * @param kind     the kind
     * @param since    the moment
     * @return true when such a run exists
     */
    boolean existsByTicketIdAndKindAndCreatedAtAfter(UUID ticketId, AgentRunKind kind, Instant since);

    /**
     * Makes a fired run unfired again, so the next fire claims it, unless it changed since it was
     * read: a start, a cancel or another sweeper that came first keeps its change.
     *
     * @param id      the run
     * @param queued  QUEUED
     * @param firedAt the fire moment the sweeper read
     * @param uncount 1 when the fire does not count toward the run's fires, because the vendor
     *                refused it for its limit, else 0
     * @param now     the moment of the change
     * @return 1 when the run is unfired now, 0 when it changed meanwhile
     */
    @Modifying
    @Query("""
            UPDATE AgentRun r SET r.firedAt = NULL, r.fireStatus = NULL, r.fireCount = r.fireCount - :uncount,
                                  r.updatedAt = :now
            WHERE r.id = :id AND r.state = :queued AND r.firedAt = :firedAt
            """)
    int unfire(@Param("id") UUID id, @Param("queued") AgentRunState queued, @Param("firedAt") Instant firedAt,
               @Param("uncount") int uncount, @Param("now") Instant now);

    /**
     * Ends the wait of a run for the pull request of another ticket, unless the run left the
     * state or waits for another ticket by now.
     *
     * @param id                 the run
     * @param waitingForTicketId the ticket it waited for
     * @param queued             QUEUED
     * @param now                the moment of the change
     * @return 1 when the wait ended now, 0 otherwise
     */
    @Modifying
    @Query("""
            UPDATE AgentRun r SET r.waitingForTicketId = NULL, r.updatedAt = :now
            WHERE r.id = :id AND r.state = :queued AND r.waitingForTicketId = :waitingForTicketId
            """)
    int endWait(@Param("id") UUID id, @Param("waitingForTicketId") UUID waitingForTicketId,
                @Param("queued") AgentRunState queued, @Param("now") Instant now);

    /**
     * Tells whether a ticket has a run of a kind in one of the states.
     *
     * @param ticketId the ticket
     * @param kind     the run kind
     * @param states   the states
     * @return true when such a run exists
     */
    boolean existsByTicketIdAndKindAndStateIn(UUID ticketId, AgentRunKind kind, Collection<AgentRunState> states);

    /**
     * Tells whether a plan version has a run of a kind, in any state.
     *
     * @param planId the plan version
     * @param kind   the run kind
     * @return true when such a run exists
     */
    boolean existsByPlanIdAndKind(UUID planId, AgentRunKind kind);

    /**
     * Lists the runs in a state that wait for the build of another ticket.
     *
     * @param state QUEUED
     * @return the runs
     */
    List<AgentRun> findAllByStateAndWaitingForTicketIdIsNotNull(AgentRunState state);

    /**
     * Lists the runs in one of the states that are the newest run of their ticket, for the morning reminder of
     * the runs that did not finish and wait to be retried: a newer run on the ticket means a person, or the
     * agent, already went on. A run whose ticket was deleted has no ticket to remind about.
     *
     * @param states FAILED and TIMED_OUT
     * @return the runs, oldest first, so the ticket that waited longest is named first
     */
    @Query("""
            SELECT r FROM AgentRun r
            WHERE r.state IN :states AND r.ticketId IS NOT NULL
              AND NOT EXISTS (SELECT n.id FROM AgentRun n WHERE n.ticketId = r.ticketId AND n.createdAt > r.createdAt)
            ORDER BY r.createdAt ASC, r.id ASC
            """)
    List<AgentRun> findNewestRunOfEachTicketInStates(@Param("states") Collection<AgentRunState> states);
}
