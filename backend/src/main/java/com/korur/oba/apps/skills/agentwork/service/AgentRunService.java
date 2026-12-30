package com.korur.oba.apps.skills.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFinishRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Write operations on agent runs: queueing, firing, starting and ending them.
 *
 * A person starts an agent on a ticket, or a duty run starts its own agent on a new ticket that agent
 * made; both only on a ticket in TODO. A ticket has at most one QUEUED or RUNNING run, which the
 * database holds with a partial unique index, and at most three PLAN runs a day. A run is fired only
 * after the transaction that stored it commits, and every change of its state is a conditional update,
 * so two transitions that race never both apply.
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
     * A skip for an agent that cannot be started, a ticket not in TODO or an approved plan sends the person
     * who made the assignment a direct message in the agent's name with the reason, so the assignment does
     * not fail in silence, except for an API agent, which an assignment never starts, so its assigner expects
     * no run.
     *
     * @param organizationId the organization of the ticket's board
     * @param ticketId       the ticket
     * @param agentUserId    the assigned user
     * @param actorKind      the kind of the user who made the assignment
     * @param actorId        the user who made the assignment, told when it starts no plan run
     * @return the QUEUED run, or empty when the assignment starts nothing
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_OPEN when the
     *         ticket has an open run, also when another one was queued in parallel
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the
     *         ticket used its PLAN runs of the day
     */
    Optional<AgentRun> queuePlanRun(UUID organizationId, UUID ticketId, UUID agentUserId, UserKind actorKind,
                                    UUID actorId);

    /**
     * Claims the next run of an agent for a fire, in its own transaction, serialised per agent. The next
     * run is the QUEUED run that was never fired and waits for nothing, ordered CI_FIX, FIX, BUILD, PLAN,
     * DUTY, then oldest first. Nothing is claimed while the agent has as many busy runs as it may, or its
     * routine used its fires of the hour. A run whose ticket was deleted meanwhile is cancelled instead, and
     * so is a DUTY run whose duty is no longer ACTIVE or has another agent. A run whose workflow the current
     * release of its repository does not deliver ends as FAILED; a DUTY run needs it in the repository of its
     * duty, ACTIVE and on github.com. After each of these the next run gets the turn. The fire text of a DUTY
     * run names no ticket.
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
     * The ticket moves from TODO to IN_PROGRESS in the agent's name. A DUTY run has no ticket, so it stores no
     * ticket text and moves nothing.
     *
     * A run whose ticket is gone, DONE or no longer assigned to its agent is cancelled instead, and so is a
     * DUTY run whose duty is stopped, paused, gone or given to another agent. The cancel is kept although the
     * start is refused. An agent that already has as many RUNNING runs as it may is refused, and the run stays
     * QUEUED. A session other than the one the run's fire started is refused too while the run session setting
     * requires it, and the run stays QUEUED for that session;
     * otherwise it is logged and may start the run. A routine agent's run that no fire named a session for
     * is refused and logged the same way. The agent's fire lock, then the ticket row or the duty row of a DUTY
     * run, then the run row are locked, in that order. An accepted start writes an AGENT_RUN_STARTED entry on the
     * agent's user audit trail with the run and its session.
     *
     * @param agent      the calling agent
     * @param runId      the run
     * @param sessionId  the session's id
     * @param sessionUrl the session's URL, or null to keep the one the fire returned
     * @param releaseNumber the number of the verified release the session printed the workflow from, or null
     *                   when it reported none; stored as a record, never checked
     * @return the RUNNING run
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_QUEUED when
     *         the run is not QUEUED; STA_AGENT_RUN_TICKET_CLOSED when its ticket is closed;
     *         STA_AGENT_RUN_AGENT_BUSY when the agent runs as many runs as it may; SKL_AGW_044 when the
     *         session is not the one the run's fire started, or no fire named one, and the run session
     *         setting requires it; SKL_AGW_052 when the duty of a DUTY run no longer wants the run
     */
    AgentRun start(User agent, UUID runId, String sessionId, String sessionUrl, Integer releaseNumber);

    /**
     * Stores the plan a RUNNING PLAN run proposes as the next version of the ticket's AGENT plan in Skills,
     * creating that plan with its first version, with the repository, the file scope and the SHA-256 of
     * the ticket text the run served, and comments in the agent's name that it waits for approval. The new
     * version is open for review; an earlier version nobody decided on is replaced by it. A person
     * decides it as plan feedback, after which {@link #queueAfterDecision} queues the run it asks for.
     *
     * @param agent   the calling agent
     * @param runId   the PLAN run
     * @param request the repository, the plan text and the file scope
     * @return the stored version
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_PLAN_RUN
     *         for another kind; STA_AGENT_RUN_NOT_RUNNING when the run is not RUNNING;
     *         STA_AGENT_PLAN_STORED_IN_PARALLEL when another version of the ticket was stored meanwhile
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_AGENT_RUN_REPOSITORY_NOT_ALLOWED when the repository is not an ACTIVE repository of the
     *         organization's Skills repository list, VAL_AGENT_PLAN_FILE_SCOPE_INVALID, SKL_AGW_055 when a duty
     *         started the work on the ticket and the repository is not the one of that duty, or the duty is
     *         gone, or VAL_AGENT_PLAN_FILE_SCOPE_REQUIRED when the file scope is empty and the ticket is not
     *         worked without a pull request (a drill, or an incident with a playbook)
     */
    AgentPlanVersionResponse submitPlan(User agent, UUID runId, AgentPlanSubmitRequest request);

    /**
     * Ends the agent's RUNNING run as SUCCEEDED for its session, which frees one of the agent's slots, so
     * its next queued run is fired after the commit. The ticket keeps its status: the pull request's CI
     * moves it on. A BUILD run on a ticket worked without a pull request (a drill, or an incident with a
     * playbook) that reports no pull request moves the ticket from TODO or IN_PROGRESS to IN_REVIEW instead,
     * since no CI will: a person checks the results and closes it.
     *
     * A PLAN run must have submitted a plan. A BUILD run reports the pull request it opened, which must be
     * a GitHub pull request in the repository of the approved plan, and no other run reports one; the BUILD
     * run of a ticket worked without a pull request may report none, since its steps change no code. The pull
     * request is read from GitHub and linked to the ticket only when the organization owns the GitHub
     * integration, the repository is one of the GitHub organization's and the head branch is the run's, in
     * that repository and not in a fork; the link stores the repository as GitHub spells it. Any refusal leaves the run RUNNING and stores nothing.
     *
     * @param agent   the calling agent
     * @param runId   the run
     * @param request the pull request the run opened, or null for a run that opens none
     * @return the SUCCEEDED run, without its session link
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run, or the caller is not an agent; AGW_GITHUB_NOT_CONFIGURED
     *         when the organization does not own the GitHub integration; AGW_GITHUB_REPOSITORY_NOT_FOUND when the
     *         GitHub installation does not list the repository; AGW_GITHUB_PULL_REQUEST_NOT_FOUND when GitHub has
     *         no such pull request
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent; SEC_AGENT_RUN_PULL_REQUEST_FROM_FORK when the pull
     *         request's head branch is in a fork or in a repository GitHub no longer has
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_RUNNING
     *         when the run is not RUNNING; STA_AGENT_RUN_PLAN_NOT_SUBMITTED for a PLAN run without a plan;
     *         STA_AGENT_PULL_REQUEST_ALREADY_LINKED when the pull request, or another open one of the ticket,
     *         is linked already
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_AGENT_RUN_PULL_REQUEST_REPORT when the report does not fit the kind;
     *         VAL_AGENT_RUN_PULL_REQUEST_URL_INVALID, VAL_AGENT_RUN_PULL_REQUEST_REPOSITORY_MISMATCH or
     *         VAL_AGENT_RUN_PULL_REQUEST_BRANCH_MISMATCH for a BUILD run's pull request
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException UPS_GITHUB_UNREACHABLE,
     *         UPS_GITHUB_CREDENTIALS_REFUSED or UPS_GITHUB_RATE_LIMITED when the GitHub read fails
     */
    AgentRunResponse finish(User agent, UUID runId, AgentRunFinishRequest request);

    /**
     * Ends the agent's RUNNING run as FAILED with the reason its session gives, moves the ticket back to
     * TODO and comments the kind, the reason and the session URL in the agent's name. The end frees one
     * of the agent's slots, so its next queued run is fired after the commit.
     *
     * @param agent   the calling agent
     * @param runId   the run
     * @param request the reason code and an optional detail
     * @return the FAILED run, without its session link
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_RUNNING
     *         when the run is not RUNNING
     */
    AgentRunResponse fail(User agent, UUID runId, AgentRunFailRequest request);

    /**
     * Queues the ticket's newest run again for a person, when it FAILED, TIMED_OUT or was CANCELLED: the
     * same kind for the same agent, and a run after the plan on the same APPROVED plan. A PLAN retry counts
     * against the ticket's PLAN runs of the day. The run is fired after the commit.
     *
     * @param user           the person; an agent is refused
     * @param organizationId the organization of the board
     * @param boardId        the board
     * @param ticketId       the ticket
     * @return the QUEUED run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 for an agent caller;
     *         GEN_SEC_003 when the person is neither an ADMIN or OWNER nor the owner of the agent the retry
     *         queues
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_TICKET_NOT_FOUND when the
     *         board of the organization has no such ticket
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_OPEN when the
     *         ticket has an open run; STA_AGENT_RUN_NOTHING_TO_RETRY when the ticket is DONE, never had a
     *         run, its newest run succeeded, or its plan is no longer APPROVED
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_AGENT_RUN_AGENT_NOT_STARTABLE when the agent is no longer assigned or cannot be fired
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when a
     *         PLAN retry finds the ticket's PLAN runs of the day used
     */
    AgentRunResponse retry(User user, UUID organizationId, UUID boardId, UUID ticketId);

    /**
     * Cancels a QUEUED or RUNNING run of a ticket for a person. A run that held one of its agent's slots
     * frees it, so the agent's next queued run is fired after the commit. The ticket keeps its status.
     *
     * @param user           the person; an agent is refused
     * @param organizationId the organization of the board
     * @param boardId        the board
     * @param ticketId       the ticket
     * @param runId          the run
     * @return the CANCELLED run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 for an agent caller;
     *         GEN_SEC_003 when the person is neither an ADMIN or OWNER nor the owner of the run's agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_TICKET_NOT_FOUND when the
     *         board of the organization has no such ticket; NOT_AGENT_RUN_FOUND when the ticket has no such run
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_RUNNING
     *         when the run had ended
     */
    AgentRunResponse cancelByUser(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID runId);

    /**
     * Cancels the open run of the given agents on a ticket, in the caller's transaction: the agents
     * were removed from the ticket's assignees. The ticket row is locked before any run row, as a start
     * does.
     *
     * @param organizationId the ticket's organization
     * @param ticketId       the ticket
     * @param agentUserIds   the removed assignees; a person among them has no run
     * @param reason         the reason code the run records
     */
    void cancelOpenRunsOf(UUID organizationId, UUID ticketId, Collection<UUID> agentUserIds, String reason);

    /**
     * Cancels the open run of a ticket, whichever agent it belongs to, in the caller's transaction: the
     * ticket was moved to DONE or deleted. The ticket row is locked before any run row, as a start does.
     *
     * @param organizationId the ticket's organization
     * @param ticketId       the ticket
     * @param reason         the reason code the run records
     */
    void cancelOpenRuns(UUID organizationId, UUID ticketId, String reason);

    /**
     * Purpose:
     * Cancels the open run of a duty, QUEUED or RUNNING, in the caller's transaction, so its session can neither
     * start nor finish it afterwards.
     *
     * Bigger picture:
     * The duty row is locked before any run row, as a start and a finish do. A run that ended before keeps its end,
     * and a duty without an open run changes nothing; neither is an error, so the caller's own change still commits.
     * A cancelled run that held one of its agent's slots lets the agent's next queued run fire after the commit.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param organizationId the duty's organization
     * @param dutyId         the duty
     * @param reason         the reason code the run records
     */
    void cancelOpenRunsOfDuty(UUID organizationId, UUID dutyId, String reason);

    /**
     * Queues the run a committed decision on the ticket's AGENT plan asks for: a BUILD run for an approved
     * version, which waits when another ticket builds on the same files, or a new PLAN run for a version a
     * person requested changes on, unless the ticket
     * has too many rejected versions or used its plan runs of the day, which is commented on the ticket.
     * Nothing is queued while the ticket has an open run; the end of that plan run queues it instead.
     *
     * @param organizationId organization of the plan
     * @param ticketId       the ticket of the plan
     * @param planId         the decided version, as its agent plan version row
     */
    void queueAfterDecision(UUID organizationId, UUID ticketId, UUID planId);

    /**
     * Queues the BUILD run of an approved version that never got one, for the sweep: the queue after the
     * decision failed, or found the agent unassigned or unable to start. The checks are those of
     * {@link #queueAfterDecision}. The sweep repeats the call every few minutes, so a skip is logged at debug
     * and an agent that still cannot be started is not commented on again; the decision's own queue did that.
     *
     * @param organizationId organization of the plan
     * @param ticketId       the ticket of the plan
     * @param planId         the approved version, as its agent plan version row
     * @return true when a BUILD run was queued, waiting for another ticket or not
     */
    boolean queueApprovedBuild(UUID organizationId, UUID ticketId, UUID planId);

    /**
     * Queues a PLAN run for a person who pressed Start on the ticket's runs in Skills.
     *
     * @param user           the person, never an agent; an ADMIN or OWNER, or the agent's owner
     * @param organizationId the organization
     * @param boardId        the board of the ticket
     * @param ticketId       the ticket, in TODO and without an approved plan or an open run
     * @param agentUserId    an assigned agent that can be started
     * @return the QUEUED run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the person is
     *         neither an ADMIN or OWNER nor the agent's owner
     */
    AgentRunResponse startPlan(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID agentUserId);

    /**
     * Purpose:
     * Starts work on a ticket the calling agent made during its own running duty run: the agent becomes the ticket's
     * assignee, a PLAN run that records the duty is queued, and a comment in the agent's name names the duty.
     *
     * Bigger picture:
     * Work a duty finds gets the same plan and the same approval as work a person starts. All three writes are stored
     * together or not at all, and the run is fired only after the commit. An agent that already has as many busy runs
     * as it may, or whose routine used its fires of the hour, is not refused: its run stays QUEUED and waits.
     *
     * The checks run in this order, and the first refusal stores nothing:
     * - the run is the agent's own RUNNING duty run, and its duty is ACTIVE and belongs to the agent;
     * - the duty started fewer tickets in the last 7 days than its weekly maximum, where 0 means none. Every run it
     *   started counts, a cancelled one too. The duty stays locked, so requests at the same moment are counted one
     *   after the other;
     * - the ticket is in the organization of the run, and the agent made it;
     * - the ticket never had an agent run, in any state;
     * - the ticket was made since the duty run started, never had an assignee, a removed one included, and follows no
     *   earlier ticket;
     * - the ticket is in TODO;
     * - the agent can be started, and the ticket may have another PLAN run today;
     * - the agent may open Kazan and is at least MEMBER of the ticket's board.
     *
     * A caller with its own transaction meets two conditions. It has loaded neither the ticket nor the duty in that
     * transaction, because a loaded one is not refreshed and the checks would see its old values, such as the board
     * the ticket was on before. It runs at READ COMMITTED, because at a stricter level the count can miss a start that
     * was committed while the call waited for the duty, and the duty could start more than its maximum.
     *
     * The checks cover the agent and not the session. All sessions of an agent use one machine token, so another
     * session of the same agent that knows the id of the duty run can ask for a start too, which uses up the weekly
     * maximum.
     *
     * Known limitation: a ticket does not record which run made it. A ticket that another run of the same agent made
     * while the duty run was running is therefore accepted. The agent, the organization and the weekly maximum still
     * bound it, and nothing is built before its plan is approved by an ADMIN or OWNER, or by the configured reviewer
     * agent in the repositories it may review.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param agent     the calling agent
     * @param dutyRunId the agent's running duty run
     * @param ticketId  the ticket to start, made by the agent during that run
     * @return the QUEUED PLAN run, with the duty that started it
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_AGW_012 when the agent's
     *         organization has no such run, or the caller is not an agent; SKL_AGW_039 when the organization has no
     *         such ticket; KAZ_NOT_002 when the agent is not a member of the ticket's board
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SKL_AGW_001 when the run belongs to
     *         another agent; KAZ_SEC_002 when the agent's role on the ticket's board is below MEMBER
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_AGW_053 when the run works on a
     *         ticket; SKL_AGW_019 when the run is not RUNNING; SKL_AGW_054 when the duty of the run is stopped, paused,
     *         gone or belongs to another agent; SKL_DTY_009 when the duty used its weekly maximum; SKL_DTY_010 when the
     *         ticket is not a new one the agent made during the run; SKL_DTY_011 when the ticket is not in TODO;
     *         SKL_DTY_012 when the ticket had an agent run before; SKL_AGW_016 when another run of the ticket was
     *         queued in parallel
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_AGW_011 when the agent cannot be
     *         started; APP_VAL_002 when the agent may not open Kazan in the organization
     * @throws com.korur.oba.dojo.exception.internal.business.TooManyRequestsException GEN_API_004 when the ticket used
     *         its PLAN runs of the day
     */
    AgentRun startTicketByDutyRun(User agent, UUID dutyRunId, UUID ticketId);

    /**
     * Answers the calling agent's session before a push, as
     * {@link com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService#findPushAllowance} decides, and
     * stamps the time of an allowance onto the agent's own open pull request on the branch. A head move of
     * that pull request with no allowance since the move before it is then known to have skipped this check.
     *
     * @param agent   the calling agent
     * @param request the repository as "owner/name" in any case, the branch the session pushes, and the id of the
     *                session that pushes, null when an older oba sent none
     * @return the answer of the query
     */
    AgentPushAllowanceResponse allowPush(User agent, AgentPushAllowanceQueryRequest request);
}
