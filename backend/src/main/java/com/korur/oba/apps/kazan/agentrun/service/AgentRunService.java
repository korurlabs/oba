package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.AgentRunFireClaim;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Write operations on agent runs: queueing, firing, starting and ending them.
 *
 * Only a person starts an agent, and only on a ticket in TODO. A ticket has at most one QUEUED or
 * RUNNING run, which the database holds with a partial unique index, and at most three PLAN runs a
 * day. A run is fired only after the transaction that stored it commits, and every change of its
 * state is a conditional update, so two transitions that race never both apply.
 */
public interface AgentRunService {

    /**
     * Queues a PLAN run for an agent a person assigned to a ticket, in the transaction of the
     * assignment, and asks for it to be fired once that transaction commits. A refusal therefore rolls
     * the assignment back.
     *
     * The checks run in order, and a skip is logged:
     * - the change was made by a person, else a skip;
     * - the user is an ACTIVE ROUTINE agent of the organization with a routine and an owner who is an
     *   ACTIVE person and member, else a skip (a person assignee is the usual case);
     * - the ticket belongs to the organization and is in TODO, else a skip;
     * - the ticket has no APPROVED plan, else a skip;
     * - the ticket has no QUEUED or RUNNING run, else 409;
     * - the ticket created fewer PLAN runs in the last 24 hours than it may, else 429.
     *
     * @param organizationId the organization of the ticket's board
     * @param ticketId       the ticket
     * @param agentUserId    the assigned user
     * @param actorKind      the kind of the user who made the assignment
     * @return the QUEUED run, or empty when the assignment starts nothing
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_OPEN when the
     *         ticket has an open run, also when another one was queued in parallel
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the
     *         ticket used its PLAN runs of the day
     */
    Optional<AgentRun> enqueuePlan(UUID organizationId, UUID ticketId, UUID agentUserId, UserKind actorKind);

    /**
     * Claims the next run of an agent for a fire, in its own transaction, serialised per agent. The next
     * run is the QUEUED run that was never fired and waits for nothing, ordered CI_FIX, FIX, BUILD, PLAN,
     * then oldest first. Nothing is claimed while the agent has as many busy runs as it may, or its
     * routine used its fires of the hour. A run whose ticket was deleted meanwhile is cancelled instead.
     *
     * @param organizationId the organization of the agent
     * @param agentUserId    the agent
     * @return the claimed run with its fire text, or empty when nothing may be fired now
     */
    Optional<AgentRunFireClaim> claimNextFire(UUID organizationId, UUID agentUserId);

    /**
     * Records the vendor's answer to the fire of a claimed run. FIRED, RATE_LIMITED and FAILED keep the
     * run QUEUED, the latter two for a refire; UNAUTHORIZED ends it as FAILED, moves its ticket back to
     * TODO and comments in the agent's name that an ADMIN must rotate the routine secret.
     *
     * @param runId  the claimed run
     * @param result the vendor's answer
     */
    void recordFire(UUID runId, RoutineFireResult result);

    /**
     * Ends a claimed run whose routine could not be fired, because its agent or the agent's owner no
     * longer qualifies, as FAILED, moves its ticket back to TODO and comments in the agent's name.
     *
     * @param runId the claimed run
     */
    void failUnfireable(UUID runId);

    /**
     * Starts a run for the agent's session: QUEUED to RUNNING in one conditional update, so of two
     * starts that race only one succeeds. The run records the session and the ticket text its brief
     * serves with its SHA-256: the current text for a PLAN run, and for a BUILD, FIX or CI_FIX run the
     * text the approved plan's PLAN run served, so a later edit of the ticket never steers the build.
     * The ticket moves from TODO to IN_PROGRESS in the agent's name.
     *
     * A run whose ticket is gone, DONE or no longer assigned to its agent is cancelled instead, and the
     * cancel is kept although the start is refused.
     *
     * @param agent      the calling agent
     * @param runId      the run
     * @param sessionId  the session's id
     * @param sessionUrl the session's URL, or null to keep the one the fire returned
     * @return the RUNNING run
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_QUEUED when
     *         the run is not QUEUED; STA_AGENT_RUN_TICKET_CLOSED when its ticket is closed
     */
    AgentRun start(User agent, UUID runId, String sessionId, String sessionUrl);

    /**
     * Cancels the open run of the given agents on a ticket, in the caller's transaction: the agents
     * were removed from the ticket's assignees.
     *
     * @param ticketId     the ticket
     * @param agentUserIds the removed assignees; a person among them has no run
     * @param reason       the reason code the run records
     */
    void cancelOpenRunsOf(UUID ticketId, Collection<UUID> agentUserIds, String reason);

    /**
     * Cancels the open run of a ticket, whichever agent it belongs to, in the caller's transaction: the
     * ticket was moved to DONE or deleted.
     *
     * @param ticketId the ticket
     * @param reason   the reason code the run records
     */
    void cancelOpenRuns(UUID ticketId, String reason);
}
