package com.korur.oba.apps.skills.agentwork.validator;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunExceptionLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentWorkflowExceptionLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.util.RepositoryPathUtil;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

/**
 * Refuses agent run requests: a second open run on a ticket, a ticket over its plan runs of the day,
 * a run of another agent, a start on a run that is not QUEUED, whose ticket is closed, whose duty no longer
 * wants it or whose agent is busy, a session call on a run that is not RUNNING, a write for a duty by a ticket run
 * or by a run whose duty is no longer active for its agent, the start of a ticket by a duty run that has no start
 * left or on a ticket that is not a new one of its agent, a plan or a pull request report
 * the run may not make, and a retry with nothing to retry. Each refusal is logged before it is thrown. It also decides,
 * without throwing, whether the merge of an agent's pull request moves its ticket to DONE, whether an
 * assignment of an agent starts a plan run, and whether a push comes from the session of the run that owns its
 * branch, and logs a merge or an assignment that does not and a push request without a session id. In the same way it
 * tells whether a duty gets its daily run: its organization is active, its start is due, it has no
 * open run, a run of the day is left and its agent can be started. It also tells whether the UTC day that ended is
 * still to be checked for a duty, and whether a day the duty was due on passed without a run.
 */
@Component
@RequiredArgsConstructor
public class AgentRunValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunValidator.class);

    private final AgentRunRepository agentRunRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the ticket has no QUEUED or RUNNING run, so a new run never competes with one on the
     * same branch.
     *
     * @param openRunExists whether the ticket has an open run
     * @param ticketId      the ticket
     * @param agentUserId   the agent a run was asked for
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_OPEN} naming the ticket
     */
    public void ensureNoOpenRun(boolean openRunExists, UUID ticketId, UUID agentUserId) {
        if (!openRunExists) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_ALREADY_OPEN,
                ticketId, agentUserId);
        throw openRun(ticketId);
    }

    /**
     * Turns a store that failed on the one-open-run-per-ticket index into the same refusal as the
     * check before it: another run was queued between the check and the store. Any other failure is
     * left to the caller, which re-throws it.
     *
     * @param exception   the failure of the store
     * @param ticketId    the ticket
     * @param agentUserId the agent a run was asked for
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_OPEN}
     *         naming the ticket when the index refused the run
     */
    public void ensureNoParallelRun(DataIntegrityViolationException exception, UUID ticketId, UUID agentUserId) {
        if (!violatesOpenRunConstraint(exception)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OPENED_IN_PARALLEL,
                ticketId, agentUserId);
        throw openRun(ticketId);
    }

    /**
     * Ensures the ticket created fewer PLAN runs in the window than it may, counted in any state, so a ticket
     * that keeps failing or is reassigned in a loop stops spending sessions. The refusal names the wait until the
     * oldest of them leaves the window, and never less than {@link AgentRunConstant#MIN_RETRY_AFTER}.
     *
     * @param ticketId    the ticket
     * @param agentUserId the agent a run was asked for
     * @param maxPlanRuns the most PLAN runs the ticket may create in the window
     * @param window      how far back a PLAN run counts
     * @param now         the time of the request
     * @throws TooManyRequestsException GEN_API_004 with the wait before a retry in Retry-After
     */
    public void ensurePlanRunLimitNotReached(UUID ticketId, UUID agentUserId, int maxPlanRuns, Duration window,
                                             Instant now) {
        Instant since = now.minus(window);
        long planRuns = agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                since);
        // Below its limit the ticket may plan again, and its oldest plan run is not read.
        if (planRuns < maxPlanRuns) {
            return;
        }
        AgentRun oldestPlanRun = agentRunRepository.findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(
                ticketId, AgentRunKind.PLAN, since).orElse(null);
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_RUN_LIMIT_REACHED,
                ticketId, agentUserId, planRuns);
        throw new TooManyRequestsException(ExceptionApiError.TOO_MANY_REQUESTS,
                buildRetryAfter(oldestPlanRun, window, now));
    }

    /**
     * How long a ticket at its plan run limit waits until its oldest PLAN run leaves the window. A run that left the
     * window meanwhile, or a wait no longer than {@link AgentRunConstant#MIN_RETRY_AFTER}, names that least wait.
     */
    private static Duration buildRetryAfter(AgentRun oldestPlanRun, Duration window, Instant now) {
        // The oldest plan run left the window between the count and this read, so a plan run is free at once.
        if (oldestPlanRun == null) {
            return AgentRunConstant.MIN_RETRY_AFTER;
        }
        Duration untilTheOldestLeaves = Duration.between(now, oldestPlanRun.getCreatedAt().plus(window));
        // A wait no longer than the least one names the least one, so a client never retries at once.
        if (untilTheOldestLeaves.compareTo(AgentRunConstant.MIN_RETRY_AFTER) <= 0) {
            return AgentRunConstant.MIN_RETRY_AFTER;
        }
        return untilTheOldestLeaves;
    }

    /**
     * Ensures the run belongs to the calling agent, so one agent's session never acts on another's run.
     *
     * @param run      the run
     * @param callerId the calling agent
     * @throws ForbiddenException {@link ExceptionDomainSkillsError#AGW_RUN_OF_ANOTHER_AGENT} naming the run
     */
    public void ensureRunOfCaller(AgentRun run, UUID callerId) {
        if (run.getAgentUserId().equals(callerId)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OF_ANOTHER_AGENT,
                run.getId(), callerId);
        throw new ForbiddenException(ExceptionDomainSkillsError.AGW_RUN_OF_ANOTHER_AGENT,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * @param runId          the run asked for
     * @param organizationId the organization of the caller
     * @return {@link ExceptionDomainSkillsError#AGW_RUN_NOT_FOUND} naming the run, logged
     */
    public NotFoundException runNotFound(UUID runId, UUID organizationId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_FOUND,
                runId, organizationId);
        return new NotFoundException(ExceptionDomainSkillsError.AGW_RUN_NOT_FOUND,
                Map.of(AgentRunConstant.FIELD_RUN_ID, runId.toString()));
    }

    /**
     * Ensures the run was found, and returns it.
     *
     * @param found          the run as read, empty when there is no such run
     * @param runId          the run asked for
     * @param organizationId the organization of the caller
     * @return the run
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_FOUND} naming the run
     */
    public AgentRun ensureRunFound(Optional<AgentRun> found, UUID runId, UUID organizationId) {
        return found.orElseThrow(() -> runNotFound(runId, organizationId));
    }

    /**
     * Ensures the ticket is still there: the lock of its row found it. A ticket that is gone is on no board.
     *
     * @param live     whether the ticket's row was found and locked
     * @param boardId  the board of the request
     * @param ticketId the ticket asked for
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_TICKET_NOT_FOUND} naming the ticket
     */
    public void ensureTicketOnBoard(boolean live, UUID boardId, UUID ticketId) {
        if (live) {
            return;
        }
        throw ticketNotInBoard(boardId, ticketId);
    }

    /**
     * Ensures a live ticket of the board was found, and returns it, so a request never acts on a ticket of
     * another board or organization through its id.
     *
     * @param ticket   the live ticket of the board in the organization, empty when there is none
     * @param boardId  the board of the request
     * @param ticketId the ticket asked for
     * @return the ticket
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_TICKET_NOT_FOUND} naming the ticket
     */
    public AgentTicketView ensureTicketOnBoard(Optional<AgentTicketView> ticket, UUID boardId, UUID ticketId) {
        return ticket.orElseThrow(() -> ticketNotInBoard(boardId, ticketId));
    }

    /**
     * @param boardId  the board of the request
     * @param ticketId the ticket asked for
     * @return {@link ExceptionDomainSkillsError#AGW_TICKET_NOT_FOUND} naming the ticket, logged
     */
    private NotFoundException ticketNotInBoard(UUID boardId, UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.TICKET_NOT_IN_BOARD,
                boardId, ticketId);
        return new NotFoundException(ExceptionDomainSkillsError.AGW_TICKET_NOT_FOUND,
                Map.of(AgentRunConstant.FIELD_BOARD_ID, boardId.toString(),
                        AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * @param run the run that is not QUEUED
     * @return {@link ExceptionDomainSkillsError#AGW_RUN_NOT_QUEUED} naming the run and its state, logged
     */
    public ConflictException notQueued(AgentRun run) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_QUEUED,
                run.getId(), run.getState());
        return new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_QUEUED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_STATE, run.getState().name()));
    }

    /**
     * @param run the run whose ticket is gone, DONE or no longer assigned to its agent
     * @return {@link ExceptionDomainSkillsError#AGW_RUN_TICKET_CLOSED} naming the run, logged
     */
    public ConflictException ticketClosed(AgentRun run) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_TICKET_CLOSED,
                run.getId(), run.getTicketId());
        return new ConflictException(ExceptionDomainSkillsError.AGW_RUN_TICKET_CLOSED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Ensures the run's ticket is still there: the lock of its row found it.
     *
     * @param live whether the ticket's row was found and locked
     * @param run  the run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_TICKET_CLOSED} naming the run
     */
    public void ensureTicketOpen(boolean live, AgentRun run) {
        if (live) {
            return;
        }
        throw ticketClosed(run);
    }

    /**
     * Ensures the run's ticket was found live, and returns it.
     *
     * @param ticket the run's live ticket, empty when it is gone
     * @param run    the run
     * @return the ticket
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_TICKET_CLOSED} naming the run
     */
    public AgentTicketView ensureTicketOpen(Optional<AgentTicketView> ticket, AgentRun run) {
        return ticket.orElseThrow(() -> ticketClosed(run));
    }

    /**
     * A build or fix run serves the ticket text its approved plan was made from; a run whose plan or
     * plan run no longer holds that text cannot start without serving a later edit instead.
     *
     * @param run the build or fix run
     * @return the failure, logged at error, for the caller to throw
     */
    public IllegalStateException planTextMissing(AgentRun run) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_PLAN_TEXT_MISSING,
                run.getId(), run.getPlanId());
        return new IllegalStateException(AgentRunExceptionLogConstant.RUN_PLAN_TEXT_MISSING);
    }

    /**
     * Ensures the plan of a build or fix run was found, and returns it.
     *
     * @param plan the run's plan, in the form the caller reads it; empty when it is gone
     * @param run  the build or fix run
     * @param <T>  the form the plan is read in
     * @return the plan
     * @throws IllegalStateException when the plan is gone, logged at error
     */
    public <T> T ensurePlanOfRun(Optional<T> plan, AgentRun run) {
        return plan.orElseThrow(() -> planTextMissing(run));
    }

    /**
     * Ensures the run is RUNNING: a session acts only on the run it started, and never on one that ended,
     * was cancelled or has not started yet.
     *
     * @param run the run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_RUNNING} naming the run and its state
     */
    public void ensureRunning(AgentRun run) {
        if (run.getState() == AgentRunState.RUNNING) {
            return;
        }
        throw notRunning(run);
    }

    /**
     * @param run the run that is not RUNNING
     * @return {@link ExceptionDomainSkillsError#AGW_RUN_NOT_RUNNING} naming the run and its state, logged
     */
    private ConflictException notRunning(AgentRun run) {
        return notRunning(run.getId(), run.getState());
    }

    /**
     * Ensures a run read again under the row lock of its ticket or duty is still RUNNING, so a call that passed the
     * first check is refused when an end committed before it took the lock.
     *
     * @param run         the run as first read
     * @param storedState the run's state as stored now, empty when the run is gone
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_FOUND} naming the run when it is gone
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_RUNNING}
     *         naming the run and its stored state
     */
    public void ensureStillRunning(AgentRun run, Optional<AgentRunState> storedState) {
        AgentRunState state = storedState.orElseThrow(() -> runNotFound(run.getId(), run.getOrganizationId()));
        if (state == AgentRunState.RUNNING) {
            return;
        }
        throw notRunning(run.getId(), state);
    }

    /**
     * Ensures a conditional end updated the run. An end that updated no row found the run in none of the
     * states it ends from, also when another call ended it first, so the refusal names the state as stored now.
     *
     * @param ended the rows the end updated
     * @param run   the run as the caller loaded it
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_RUNNING}
     *         naming the run and its stored state
     */
    public void ensureEnded(int ended, AgentRun run) {
        if (ended != 0) {
            return;
        }
        throw notRunning(agentRunRepository.findById(run.getId()).orElse(run));
    }

    /**
     * Ensures the ticket of a RUNNING run is still there, and returns it. Deleting a ticket cancels its open
     * runs in the same transaction, so a ticket gone means the run ended meanwhile, and the refusal names the
     * run's state as stored now.
     *
     * @param ticket the run's live ticket, empty when it is gone
     * @param run    the run as the caller loaded it
     * @return the ticket
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_RUNNING}
     *         naming the run and its stored state
     */
    public AgentTicketView ensureTicketOfRunningRun(Optional<AgentTicketView> ticket, AgentRun run) {
        return ticket.orElseThrow(() -> notRunning(agentRunRepository.findById(run.getId()).orElse(run)));
    }

    /**
     * Ensures the agent runs fewer runs than it may before one more starts. The run stays QUEUED, and the
     * end of a running one fires the next.
     *
     * @param running        the agent's RUNNING runs, counted under its fire lock
     * @param maxBusyRuns    the most it may run at once
     * @param run            the run that asks to start
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_AGENT_BUSY} naming the run and the limit
     */
    public void ensureAgentNotBusy(long running, int maxBusyRuns, AgentRun run) {
        if (running < maxBusyRuns) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_AGENT_BUSY,
                run.getId(), run.getAgentUserId(), running);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_AGENT_BUSY,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_MAX_BUSY_RUNS, maxBusyRuns));
    }

    /**
     * Ensures a plan run that finishes has submitted a plan, so a ticket never waits for a decision on
     * a plan that does not exist.
     *
     * @param planSubmitted whether the run stored a plan version
     * @param run           the plan run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_PLAN_NOT_SUBMITTED} naming the run
     */
    public void ensurePlanSubmitted(boolean planSubmitted, AgentRun run) {
        if (planSubmitted) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_PLAN_NOT_SUBMITTED,
                run.getId());
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_PLAN_NOT_SUBMITTED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Ensures the run is a plan run: only a plan run proposes a plan, so a build or fix session cannot
     * replace the plan a person approved.
     *
     * @param run the run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_PLAN_RUN} naming the run and its kind
     */
    public void ensurePlanRun(AgentRun run) {
        if (run.getKind() == AgentRunKind.PLAN) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_PLAN_RUN,
                run.getId(), run.getKind());
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_PLAN_RUN,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_KIND, run.getKind().name()));
    }

    /**
     * Ensures the ticket had a run, and returns its newest, the one a retry starts again.
     *
     * @param newest   the ticket's newest run, empty when it never had one
     * @param ticketId the ticket a person asked to retry a run of
     * @return the newest run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOTHING_TO_RETRY} naming the ticket
     */
    public AgentRun ensureRunToRetry(Optional<AgentRun> newest, UUID ticketId) {
        return newest.orElseThrow(() -> nothingToRetry(ticketId));
    }

    /**
     * Ensures the newest run may be retried: its ticket is not DONE, and the run ended in a state a retry
     * starts again.
     *
     * @param stage    the ticket's stage
     * @param last     the ticket's newest run
     * @param ticketId the ticket a person asked to retry a run of
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOTHING_TO_RETRY} naming the ticket
     */
    public void ensureRetryable(AgentTicketStage stage, AgentRun last, UUID ticketId) {
        if (stage != AgentTicketStage.DONE && AgentRunConstant.RETRYABLE_STATES.contains(last.getState())) {
            return;
        }
        throw nothingToRetry(ticketId);
    }

    /**
     * Ensures a build or fix run to retry still has the plan a person approved: work after a plan is built on
     * that plan, never on one that lost its approval. A plan run needs no plan.
     *
     * @param last         the ticket's newest run
     * @param approvedPlan the run's plan while it is approved; empty when the run has none or it lost its approval
     * @param ticketId     the ticket a person asked to retry a run of
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOTHING_TO_RETRY} naming the ticket
     */
    public void ensurePlanStillApproved(AgentRun last, Optional<AgentPlanVersionView> approvedPlan, UUID ticketId) {
        if (last.getKind() == AgentRunKind.PLAN || approvedPlan.isPresent()) {
            return;
        }
        throw nothingToRetry(ticketId);
    }

    /**
     * @param ticketId the ticket a person asked to retry a run of
     * @return {@link ExceptionDomainSkillsError#AGW_RUN_NOTHING_TO_RETRY} naming the ticket, logged
     */
    private ConflictException nothingToRetry(UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOTHING_TO_RETRY,
                ticketId);
        return new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOTHING_TO_RETRY,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Ensures the agent can be started on the ticket, and returns the owner whose session it runs in: the agent
     * is assigned to the ticket and its routine can fire.
     *
     * @param ownerUserId the owner whose session the agent runs in; empty when the agent is not assigned or
     *                    cannot fire
     * @param ticketId    the ticket
     * @param agentUserId the agent
     * @return the owner
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_RUN_AGENT_NOT_STARTABLE}
     *         naming the ticket and the agent
     */
    public UUID ensureAgentStartable(Optional<UUID> ownerUserId, UUID ticketId, UUID agentUserId) {
        if (ownerUserId.isPresent()) {
            return ownerUserId.get();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_AGENT_NOT_STARTABLE,
                ticketId, agentUserId);
        throw new ValidationException(ExceptionDomainSkillsError.AGW_RUN_AGENT_NOT_STARTABLE,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString(),
                        AgentRunConstant.FIELD_AGENT_USER_ID, agentUserId.toString()));
    }

    /**
     * Ensures a plan targets a repository the organization allows agent runs in: an ACTIVE repository of
     * its Skills repository list, the repositories its people record sessions in. The caller finds that
     * repository, so the list is read through the repository domain only.
     *
     * @param run        the plan run
     * @param repository the repository the plan names, as "owner/name"
     * @param listed     the ACTIVE listed repository the plan names; empty when the list has none
     * @return the listed repository
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_RUN_REPOSITORY_NOT_ALLOWED} naming the repository
     */
    public RepositoryResponse ensureRepositoryAllowed(AgentRun run, String repository,
            Optional<RepositoryResponse> listed) {
        if (listed.isPresent()) {
            return listed.get();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_REPOSITORY_NOT_ALLOWED,
                run.getId(), repository);
        throw new ValidationException(ExceptionDomainSkillsError.AGW_RUN_REPOSITORY_NOT_ALLOWED,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Purpose:
     * Ensures a plan names the repository of the duty that started the work on its ticket.
     *
     * Bigger picture:
     * A person chose the repository a duty works in. A ticket the duty started may not lead to a plan, and later a
     * build, in another repository. When the duty is gone, its repository is unknown, so the plan is refused too.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param run        the plan run
     * @param repository the listed repository the plan names
     * @param dutyId     the duty that started the work on the ticket
     * @param duty       that duty as stored now, empty when it is gone
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_PLAN_REPOSITORY_NOT_OF_DUTY}
     */
    public void ensureRepositoryOfStartingDuty(AgentRun run, RepositoryResponse repository, UUID dutyId,
                                               Optional<Duty> duty) {
        if (duty.isPresent() && duty.get().getRepositoryId().equals(repository.id())) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_REPOSITORY_NOT_OF_DUTY,
                run.getId(), dutyId, repository.id());
        throw new ValidationException(ExceptionDomainSkillsError.AGW_PLAN_REPOSITORY_NOT_OF_DUTY);
    }

    /**
     * Ensures every file scope entry is a path or directory prefix inside the repository. The scope is
     * compared with other tickets' scopes to hold builds on shared files, so an entry that climbs out of
     * the repository or is spelled two ways would let two builds touch the same files.
     *
     * @param run   the plan run
     * @param paths the file scope
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_PLAN_FILE_SCOPE_INVALID}
     *         naming the first bad entry
     */
    public void ensureFileScope(AgentRun run, List<String> paths) {
        for (String path : paths) {
            if (!RepositoryPathUtil.isRepositoryPath(path)) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        AgentRunExceptionLogConstant.PLAN_FILE_SCOPE_INVALID, run.getId());
                throw new ValidationException(ExceptionDomainSkillsError.AGW_PLAN_FILE_SCOPE_INVALID,
                        Map.of(AgentRunConstant.FIELD_PATH, path));
            }
        }
    }

    /**
     * Ensures a plan names at least one file scope entry, unless its ticket is worked without a pull
     * request (a drill, or an incident with a playbook). An empty scope shares no file with any other
     * build, so it never waits and holds no build back. That is right for such a ticket, whose steps may
     * change no file, but a code build with an empty scope would skip the conflict check between tickets.
     *
     * @param run                the plan run
     * @param paths              the file scope
     * @param withoutPullRequest whether the run's ticket is worked without a pull request (a drill, or an
     *                           incident with a playbook)
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_PLAN_FILE_SCOPE_REQUIRED} naming the run
     */
    public void ensureFileScopeGiven(AgentRun run, List<String> paths, boolean withoutPullRequest) {
        if (!paths.isEmpty()) {
            return;
        }
        if (withoutPullRequest) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_FILE_SCOPE_EMPTY,
                run.getId());
        throw new ValidationException(ExceptionDomainSkillsError.AGW_PLAN_FILE_SCOPE_REQUIRED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Turns a store that failed on the version number of a ticket's plans into a conflict: another
     * version of the same ticket was stored between reading the last number and this store. Any other
     * failure is left to the caller, which re-throws it.
     *
     * @param exception the failure of the store
     * @param run       the plan run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_PLAN_STORED_IN_PARALLEL} naming the run
     */
    public void ensureNoParallelPlan(DataIntegrityViolationException exception, AgentRun run) {
        if (!violates(exception, Set.of(AgentRunConstant.PLAN_VERSION_UNIQUE_CONSTRAINT))) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_STORED_IN_PARALLEL,
                run.getId(), run.getTicketId());
        throw new ConflictException(ExceptionDomainSkillsError.AGW_PLAN_STORED_IN_PARALLEL,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Ensures a run reports a pull request exactly when it is a build run: a build run opens one, and no
     * other run may link a pull request to the ticket. A build run on a ticket worked without a pull request
     * (a drill, or an incident with a playbook) may also report none, since the steps of such a ticket (a
     * backup restore, for one) change no code.
     *
     * @param run                the run that finishes
     * @param pullRequestUrl     the pull request it reports, null when none
     * @param withoutPullRequest whether the run's ticket is worked without a pull request (a drill, or an
     *                           incident with a playbook)
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_RUN_PULL_REQUEST_REPORT}
     *         naming the run and its kind
     */
    public void ensurePullRequestReport(AgentRun run, String pullRequestUrl, boolean withoutPullRequest) {
        boolean reported = pullRequestUrl != null && !pullRequestUrl.isBlank();
        boolean build = run.getKind() == AgentRunKind.BUILD;
        if (reported == build) {
            return;
        }
        if (build && withoutPullRequest) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_REPORT_INVALID,
                run.getId(), run.getKind());
        throw new ValidationException(ExceptionDomainSkillsError.AGW_RUN_PULL_REQUEST_REPORT,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_KIND, run.getKind().name()));
    }

    /**
     * Ensures the URL a build run reports has the form of a GitHub pull request URL.
     *
     * @param matches        whether the URL matches that form
     * @param run            the build run
     * @param pullRequestUrl the URL it reported
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_RUN_PULL_REQUEST_URL_INVALID} naming the URL
     */
    public void ensurePullRequestUrlValid(boolean matches, AgentRun run, String pullRequestUrl) {
        if (matches) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_URL_INVALID,
                run.getId());
        throw new ValidationException(ExceptionDomainSkillsError.AGW_RUN_PULL_REQUEST_URL_INVALID,
                Map.of(AgentRunConstant.FIELD_PULL_REQUEST_URL, pullRequestUrl));
    }

    /**
     * Ensures the pull request is in the repository of the approved plan, compared ignoring case as
     * GitHub does, so a build never links work in a repository nobody approved.
     *
     * @param run        the build run
     * @param repository the pull request's repository, as "owner/name"
     * @param expected   the approved plan's repository
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_RUN_PULL_REQUEST_REPOSITORY_MISMATCH} naming both
     */
    public void ensurePullRequestRepository(AgentRun run, String repository, String expected) {
        if (repository.equalsIgnoreCase(expected)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentRunExceptionLogConstant.PULL_REQUEST_REPOSITORY_MISMATCH, run.getId(), repository, expected);
        throw new ValidationException(ExceptionDomainSkillsError.AGW_RUN_PULL_REQUEST_REPOSITORY_MISMATCH,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository,
                        AgentRunConstant.FIELD_EXPECTED_REPOSITORY, expected));
    }

    /**
     * Ensures the pull request's head branch is in the pull request's own repository, compared ignoring case
     * as GitHub does. Anyone who can read a repository can fork it and open a pull request from a branch with
     * the run's name, so only the head repository tells the run's own branch apart from such a copy. GitHub
     * gives no head repository once the fork is deleted, and that pull request is refused as well.
     *
     * @param run            the build run
     * @param headRepository the "owner/name" of the repository of the head branch, null when GitHub has none
     * @param repository     the repository the pull request was read from, which is its base
     * @throws ForbiddenException {@link ExceptionDomainSkillsError#AGW_RUN_PULL_REQUEST_FROM_FORK} naming both
     */
    public void ensurePullRequestNotFromFork(AgentRun run, String headRepository, String repository) {
        if (headRepository != null && headRepository.equalsIgnoreCase(repository)) {
            return;
        }
        String reported = headRepository == null ? "" : headRepository;
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_FROM_FORK,
                run.getId(), reported, repository);
        throw new ForbiddenException(ExceptionDomainSkillsError.AGW_RUN_PULL_REQUEST_FROM_FORK,
                Map.of(AgentRunConstant.FIELD_HEAD_REPOSITORY, reported, AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Ensures the pull request is open, a draft included. A build that ends with a closed or merged pull
     * request would leave its ticket IN_PROGRESS with no open pull request to review or watch, so any other
     * state, also one GitHub did not report, refuses the finish and the run stays RUNNING.
     *
     * @param run        the build run
     * @param state      the pull request's state, as GitHub reports it
     * @param repository the repository, as the GitHub installation spells it
     * @param number     the pull request number
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_RUN_OPEN_PULL_REQUEST_NOT_FOUND}
     *         naming the repository and the state
     */
    public void ensurePullRequestOpen(AgentRun run, GithubPullRequestState state, String repository, int number) {
        if (state == GithubPullRequestState.OPEN || state == GithubPullRequestState.DRAFT) {
            return;
        }
        String reported = state == null ? "" : state.name();
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_NOT_OPEN,
                run.getId(), repository, number, reported);
        throw new NotFoundException(ExceptionDomainSkillsError.AGW_RUN_OPEN_PULL_REQUEST_NOT_FOUND,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository, AgentRunConstant.FIELD_STATE, reported));
    }

    /**
     * Ensures the pull request comes from the branch the brief named, as GitHub reports its head, so a
     * build cannot link a pull request a person opened from another branch.
     *
     * @param run      the build run
     * @param branch   the pull request's head branch, as GitHub reports it
     * @param expected the branch of the run's brief
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_RUN_PULL_REQUEST_BRANCH_MISMATCH} naming both
     */
    public void ensurePullRequestBranch(AgentRun run, String branch, String expected) {
        if (expected.equals(branch)) {
            return;
        }
        String reported = branch == null ? "" : branch;
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_BRANCH_MISMATCH,
                run.getId(), reported, expected);
        throw new ValidationException(ExceptionDomainSkillsError.AGW_RUN_PULL_REQUEST_BRANCH_MISMATCH,
                Map.of(AgentRunConstant.FIELD_BRANCH, reported, AgentRunConstant.FIELD_EXPECTED_BRANCH, expected));
    }

    /**
     * Ensures the run's organization owns the GitHub integration.
     *
     * @param configured whether GitHub is enabled for the run's organization
     * @param run        the plan or build run
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_GITHUB_NOT_CONFIGURED} naming the run
     */
    public void ensureGithubConfigured(boolean configured, AgentRun run) {
        if (configured) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.GITHUB_NOT_CONFIGURED,
                run.getId(), run.getOrganizationId());
        throw new NotFoundException(ExceptionDomainSkillsError.AGW_GITHUB_NOT_CONFIGURED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Ensures the GitHub installation lists the repository, and returns it with its name as the installation
     * spells it.
     * A repository the installation does not list is not one an organization Owner gave the installation.
     *
     * @param installed  the installation's repository of that name, empty when it does not list it
     * @param run        the plan or build run
     * @param repository the repository the plan or the pull request URL names
     * @return the installation's repository, with its "owner/name" and GitHub's ID of it
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_GITHUB_REPOSITORY_NOT_FOUND} naming the repository
     */
    public GithubRepositoryPayload ensureRepositoryInstalled(Optional<GithubRepositoryPayload> installed, AgentRun run,
                                                             String repository) {
        if (installed.isPresent()) {
            return installed.get();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.GITHUB_REPOSITORY_NOT_FOUND,
                run.getId(), repository);
        throw new NotFoundException(ExceptionDomainSkillsError.AGW_GITHUB_REPOSITORY_NOT_FOUND,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Ensures GitHub knows the pull request, and returns it.
     *
     * @param pullRequest the pull request as GitHub answered, empty when GitHub does not know it
     * @param run         the build run
     * @param repository  the repository the URL names
     * @param number      the pull request number the URL names
     * @return the pull request
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_GITHUB_PULL_REQUEST_NOT_FOUND}
     *         naming the repository
     */
    public GithubPullRequestPayload ensurePullRequestFound(Optional<GithubPullRequestPayload> pullRequest,
                                                           AgentRun run, String repository, int number) {
        if (pullRequest.isPresent()) {
            return pullRequest.get();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_NOT_FOUND,
                run.getId(), repository, number);
        throw new NotFoundException(ExceptionDomainSkillsError.AGW_GITHUB_PULL_REQUEST_NOT_FOUND,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Turns a store that failed on a pull request index into a conflict: the pull request is linked to a
     * run already, or the ticket has another open one. Any other failure is left to the caller, which
     * re-throws it.
     *
     * @param exception  the failure of the store
     * @param run        the build run
     * @param repository the pull request's repository
     * @param number     the pull request number
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_PULL_REQUEST_ALREADY_LINKED} naming the repository
     */
    public void ensurePullRequestNotLinked(DataIntegrityViolationException exception, AgentRun run,
                                           String repository, int number) {
        if (!violates(exception, AgentRunConstant.PULL_REQUEST_UNIQUE_CONSTRAINTS)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_ALREADY_LINKED,
                run.getId(), repository, number);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_PULL_REQUEST_ALREADY_LINKED,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Whether the end of an agent's pull request ships its work: only a merge into the repository's default
     * branch does, because that branch is the one the repository's review rules keep behind a person's approval.
     * A merge into another branch, such as the branch of another pull request, has not reached the default branch
     * yet, and a default branch GitHub did not name counts as another branch, so a ticket is never closed on a
     * guess. Such a merge is not refused with an exception, because the ticket app writes inside the transaction
     * that records the merge and a throw would roll that record back; it is logged for a person instead.
     *
     * @param pullRequest   the agent's pull request, named in the log
     * @param merged        whether the pull request was merged, not only closed
     * @param baseRef       the branch the pull request merged into
     * @param defaultBranch the repository's default branch as GitHub named it; null when it named none
     * @return true for a merge into the default branch; false for a close without a merge, and for a merge into
     *         another branch, which is logged
     */
    public boolean isMergedIntoTheDefaultBranch(AgentPullRequest pullRequest, boolean merged, String baseRef,
                                                String defaultBranch) {
        // A close without a merge ships nothing, and leaves a person nothing to settle.
        if (!merged) {
            return false;
        }
        // A merge into the default branch GitHub named ships the work.
        if (defaultBranch != null && defaultBranch.equals(baseRef)) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.MERGED_OUTSIDE_DEFAULT_BRANCH,
                pullRequest.getId(), pullRequest.getNumber(), baseRef, defaultBranch, pullRequest.getTicketId());
        return false;
    }

    /**
     * Whether the merge of an agent's pull request may still move the ticket to DONE in the agent's name: only
     * while the agent is assigned to the ticket. A person may unassign the agent and take the ticket over while
     * the agent's pull request stays linked; the ticket's status is then that person's, and the merge does not
     * overwrite it. Not refused with an exception, for the same reason as {@link #isMergedIntoTheDefaultBranch};
     * it is logged for a person instead.
     *
     * @param agentAssigned whether the agent is still assigned to the ticket
     * @param pullRequest   the agent's merged pull request, named in the log
     * @param agentUserId   the agent
     * @return true while the agent is assigned; false otherwise, which is logged
     */
    public boolean isTicketStillWithTheAgent(boolean agentAssigned, AgentPullRequest pullRequest, UUID agentUserId) {
        // While the agent is assigned, the ticket's status is still the agent's to set.
        if (agentAssigned) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentRunExceptionLogConstant.TICKET_NOT_DONE_AGENT_UNASSIGNED, pullRequest.getId(),
                pullRequest.getNumber(), pullRequest.getTicketId(), agentUserId);
        return false;
    }

    /**
     * Whether the run that opened an agent's pull request still exists: the loop writes on the ticket in the name
     * of that run's agent, so without the run nothing is written. Not refused with an exception, because the loop
     * still records what GitHub reports on the pull request itself; it is logged for a person instead.
     *
     * @param openingRun  the run that opened the pull request; null when it is gone
     * @param pullRequest the agent's pull request, named in the log
     * @return true when the run exists; false otherwise, which is logged
     */
    public boolean isRunOfThePullRequestFound(AgentRun openingRun, AgentPullRequest pullRequest) {
        // The run is there, so its agent is the name the loop writes in.
        if (openingRun != null) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OF_PULL_REQUEST_MISSING,
                pullRequest.getId(), pullRequest.getAgentRunId());
        return false;
    }

    /**
     * Whether a push to an agent's own branch comes from the session of the run that owns the branch: the run
     * that opened the pull request on it, whose session keeps watching that pull request after the run ended,
     * or else the running build run that was served the branch. Every session of an agent sends the same
     * machine token, so the session id is the only thing that keeps another session of the agent, such as a
     * plan run's, from pushing there. Not refused with an exception, because the push allowance answers with a
     * reason instead.
     *
     * A request without a session id comes from an oba older than the one that sends it. It is decided as
     * before while {@link com.korur.oba.apps.skills.agentwork.properties.AgentRunProperties#isRequireRunSession}
     * is false, and refused once it is true; it is logged either way, so the switch can wait until the warnings
     * stop.
     *
     * @param sessionId         the session id the push allowance request carried; null when it carried none
     * @param run               the run that owns the branch, whose {@link AgentRun#getSessionId} the session
     *                          recorded at its start
     * @param sessionIdRequired whether a request without a session id is refused
     * @param repository        the repository of the push, named in the log
     * @param branch            the branch of the push, named in the log
     * @return true when the session id is the run's, or is missing while not required; false otherwise
     */
    public boolean isPushFromRunSession(String sessionId, AgentRun run, boolean sessionIdRequired, String repository,
                                        String branch) {
        // A session that sends its id may push only when it is the session the run recorded at its start.
        if (sessionId != null) {
            return sessionId.equals(run.getSessionId());
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PUSH_WITHOUT_SESSION_ID,
                run.getOrganizationId(), run.getAgentUserId(), repository, branch, sessionIdRequired);
        return !sessionIdRequired;
    }

    /**
     * Whether an assignment of an agent was made by a person: only a person's assignment starts an agent, so
     * agents cannot keep each other busy. An agent's assignment is not refused with an exception, because the
     * ticket change itself stands and only starts nothing; the skip is logged.
     *
     * @param actorKind      the kind of the user who made the assignment
     * @param organizationId the organization of the ticket, named in the log
     * @param ticketId       the ticket, named in the log
     * @param agentUserId    the assigned user, named in the log
     * @return true for a person's assignment; false otherwise, which is logged
     */
    public boolean isAssignedByAPerson(UserKind actorKind, UUID organizationId, UUID ticketId, UUID agentUserId) {
        // A person's assignment may start the agent.
        if (actorKind == UserKind.HUMAN) {
            return true;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.NO_RUN_QUEUED,
                organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_ACTOR_NOT_PERSON);
        return false;
    }

    /**
     * Whether an assigned user is an agent that may be started now, which it is when the routine service found
     * the owner it runs for. Not refused with an exception, for the same reason as {@link #isAssignedByAPerson}.
     * Most assignees are people, and the routine service already logged why an agent cannot start, so the skip
     * is logged at debug.
     *
     * @param ownerUserId    the owner the agent runs for; null when it cannot be started now
     * @param organizationId the organization of the ticket, named in the log
     * @param ticketId       the ticket, named in the log
     * @param agentUserId    the assigned user, named in the log
     * @return true when the agent has an owner to run for; false otherwise, which is logged
     */
    public boolean isAssignedAgentStartable(UUID ownerUserId, UUID organizationId, UUID ticketId,
                                            UUID agentUserId) {
        // An agent with an owner to run for may be started now.
        if (ownerUserId != null) {
            return true;
        }
        loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.NO_RUN_QUEUED,
                organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_NOT_FIREABLE);
        return false;
    }

    /**
     * Whether the person who assigned an agent that cannot be started expected a plan run, and so must be told
     * why none started. Only a ROUTINE agent's routine is fired, so an assignment never starts an API agent,
     * which the server runs itself by calling a model; its assigner expects no run. Any other assigned user,
     * also one that is no agent of the organization, was expected to start.
     *
     * @param agent the assigned agent; null when the user is no agent of the organization
     * @return false for an API agent; true otherwise
     */
    public boolean isAssignerExpectingAPlanRun(User agent) {
        // A user that is no agent of the organization is no API agent, so its assigner is told.
        if (agent == null) {
            return true;
        }
        return agent.getAgentDetail().getFlow() != AgentFlow.API;
    }

    /**
     * Whether the ticket an agent was assigned to is live in the assignment's organization, so a plan run has
     * something to plan. Not refused with an exception, for the same reason as {@link #isAssignedByAPerson}; the
     * skip is logged.
     *
     * @param ticket         the live ticket; null when it is deleted or of another organization
     * @param organizationId the organization of the assignment, named in the log
     * @param ticketId       the ticket, named in the log
     * @param agentUserId    the assigned agent, named in the log
     * @return true when the ticket was found; false otherwise, which is logged
     */
    public boolean isTicketToPlanFound(AgentTicketView ticket, UUID organizationId, UUID ticketId,
                                       UUID agentUserId) {
        // A live ticket of the organization has something to plan.
        if (ticket != null) {
            return true;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.NO_RUN_QUEUED,
                organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_TICKET_UNKNOWN);
        return false;
    }

    /**
     * Whether the ticket an agent was assigned to is in TODO, the only stage a plan run starts from: a plan is
     * made before the work begins. {@link #ensureTicketInTodo} refuses a person's Start in any other stage; an
     * assignment is not refused, for the same reason as {@link #isAssignedByAPerson}, and the skip is logged.
     *
     * @param ticket      the live ticket
     * @param agentUserId the assigned agent, named in the log
     * @return true when the ticket is in TODO; false otherwise, which is logged
     */
    public boolean isTicketInTodo(AgentTicketView ticket, UUID agentUserId) {
        // A plan run may start from a TODO ticket.
        if (ticket.stage() == AgentTicketStage.TODO) {
            return true;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.NO_RUN_QUEUED,
                ticket.organizationId(), ticket.id(), agentUserId, AgentRunServiceLogConstant.SKIP_TICKET_NOT_TODO);
        return false;
    }

    /**
     * Whether the ticket an agent was assigned to still waits for a plan: an approved plan is built, not planned
     * again, and a person retries the build instead. {@link #ensureNoApprovedPlan} refuses a person's Start on
     * such a ticket; an assignment is not refused, for the same reason as {@link #isAssignedByAPerson}, and the
     * skip is logged.
     *
     * @param approvedPlanExists whether the ticket has an approved plan
     * @param ticket             the live ticket, named in the log
     * @param agentUserId        the assigned agent, named in the log
     * @return true when the ticket has no approved plan; false otherwise, which is logged
     */
    public boolean isTicketWaitingForAPlan(boolean approvedPlanExists, AgentTicketView ticket, UUID agentUserId) {
        // A ticket without an approved plan still waits for one.
        if (!approvedPlanExists) {
            return true;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.NO_RUN_QUEUED,
                ticket.organizationId(), ticket.id(), agentUserId, AgentRunServiceLogConstant.SKIP_PLAN_APPROVED);
        return false;
    }

    private static ConflictException openRun(UUID ticketId) {
        return new ConflictException(ExceptionDomainSkillsError.AGW_RUN_OPEN,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Whether a store failed on the one-open-run-per-ticket index. The first constraint violation
     * among the causes names the constraint.
     */
    private static boolean violatesOpenRunConstraint(DataIntegrityViolationException exception) {
        return violates(exception, Set.of(AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT));
    }

    /**
     * Whether a store failed on one of the given constraints. The first constraint violation among the
     * causes names the constraint.
     */
    private static boolean violates(DataIntegrityViolationException exception, Set<String> constraintNames) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                for (String constraintName : constraintNames) {
                    if (constraintName.equalsIgnoreCase(name)) {
                        return true;
                    }
                }
                return false;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private ConflictException notRunning(UUID runId, AgentRunState state) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_RUNNING,
                runId, state);
        return new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_RUNNING,
                Map.of(AgentRunConstant.FIELD_RUN_ID, runId.toString(), AgentRunConstant.FIELD_STATE, state.name()));
    }

    /**
     * Refuses a run's start when the current signed release of its repository does not deliver its workflow.
     * The caller ends the run as FAILED first; the refusal tells the session to stop instead of following a
     * workflow its checkout holds outside the release.
     *
     * @param released     whether the release delivers the workflow
     * @param run          the run to start
     * @param workflowName the name of the run's workflow
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_WORKFLOW_NOT_PUBLISHED}
     *         naming the run and the workflow
     */
    public void ensureWorkflowPublished(boolean released, AgentRun run, String workflowName) {
        if (released) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentWorkflowExceptionLogConstant.WORKFLOW_NOT_PUBLISHED,
                run.getId(), run.getOrganizationId(), workflowName);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_WORKFLOW_NOT_PUBLISHED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentWorkflowConstant.FIELD_WORKFLOW, workflowName));
    }

    /**
     * Refuses a person's Start on a ticket that is not in TODO: a plan is made before the work begins.
     *
     * @param ticketId the ticket
     * @param status   its status
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_TICKET_NOT_TODO}
     */
    public void ensureTicketInTodo(UUID ticketId, AgentTicketStage status) {
        if (status == AgentTicketStage.TODO) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_TICKET_NOT_TODO,
                ticketId, status);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_TICKET_NOT_TODO,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Refuses a person's Start on a ticket with an approved plan: an approved plan is built, not planned again.
     *
     * @param approved whether the ticket has an approved plan
     * @param ticketId the ticket a person pressed Start on
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_PLAN_APPROVED} naming the ticket
     */
    public void ensureNoApprovedPlan(boolean approved, UUID ticketId) {
        if (!approved) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_PLAN_APPROVED, ticketId);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_PLAN_APPROVED,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Purpose:
     * Logs and builds the refusal of a run whose duty no longer wants it.
     *
     * Bigger picture:
     * The start cancels such a run first, so the agent does no work nobody wants any more.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param run the cancelled run, whose duty is stopped, paused, gone or given to another agent
     * @return {@link ExceptionDomainSkillsError#AGW_RUN_DUTY_NOT_WANTED}, logged
     */
    public ConflictException dutyNotWanted(AgentRun run) {
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OF_DUTY_NOT_STARTED,
                run.getId(), run.getDutyId());
        return new ConflictException(ExceptionDomainSkillsError.AGW_RUN_DUTY_NOT_WANTED);
    }

    /**
     * Purpose:
     * Ensures a run read again under its duty's row lock is still {@link AgentRunState#QUEUED}.
     *
     * Bigger picture:
     * A start that waited for the lock must not cancel the run that another start has made
     * {@link AgentRunState#RUNNING} meanwhile.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param run         the run as first read
     * @param storedState the run's state as stored now, empty when the run is gone
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_FOUND} when the run is gone
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_QUEUED}
     */
    public void ensureStillQueued(AgentRun run, Optional<AgentRunState> storedState) {
        AgentRunState state = storedState.orElseThrow(() -> runNotFound(run.getId(), run.getOrganizationId()));
        if (state == AgentRunState.QUEUED) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_QUEUED,
                run.getId(), state);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_QUEUED);
    }

    /**
     * Purpose:
     * Ensures the duty of a duty run is there, and returns it.
     *
     * Bigger picture:
     * The database keeps the duty of every run, so a missing one is a server failure and not a mistake of the caller.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param duty the run's duty, empty when it is missing
     * @param run  the duty run
     * @return the duty
     * @throws InternalServerErrorException {@link ExceptionInternalError#UNEXPECTED}
     */
    public Duty ensureDutyOfRun(Optional<Duty> duty, AgentRun run) {
        if (duty.isPresent()) {
            return duty.get();
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_DUTY_MISSING,
                run.getId(), run.getDutyId());
        throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
    }

    /**
     * Purpose:
     * Ensures the run is a duty run.
     *
     * Bigger picture:
     * Only a duty run may write for a duty. A run of any other kind works on a ticket and has no duty.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param run the run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_DUTY_RUN}
     */
    public void ensureDutyRun(AgentRun run) {
        if (run.getKind() == AgentRunKind.DUTY) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_DUTY_RUN,
                run.getId(), run.getKind());
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_DUTY_RUN);
    }

    /**
     * Purpose:
     * Ensures the duty of a duty run is {@link DutyStatus#ACTIVE} and still belongs to the agent of the run.
     *
     * Bigger picture:
     * A run may not write for a duty that is stopped, paused, gone or given to another agent. The refusal does not
     * change the run, so it can still finish or fail. The start of a duty run applies the same rule.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param duty the run's duty as stored now, empty when it is gone
     * @param run  the duty run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_DUTY_NOT_ACTIVE_FOR_AGENT}
     */
    public void ensureDutyActiveForRun(Optional<Duty> duty, AgentRun run) {
        if (duty.isPresent() && duty.get().getStatus() == DutyStatus.ACTIVE
                && duty.get().getAgentUserId().equals(run.getAgentUserId())) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_DUTY_NOT_ACTIVE_FOR_AGENT,
                run.getId(), run.getDutyId());
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_DUTY_NOT_ACTIVE_FOR_AGENT);
    }

    /**
     * Purpose:
     * Ensures the duty started fewer tickets in the window than it may.
     *
     * Bigger picture:
     * Every started ticket costs agent sessions, so a person sets on the duty how many it may start. A maximum
     * of 0 means that the duty starts none.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param duty           the duty of the run
     * @param runId          the duty run that asks for the start
     * @param startsInWindow the tickets the duty started within {@link AgentRunConstant#DUTY_TICKET_START_WINDOW}
     * @throws ConflictException {@link ExceptionDomainSkillsError#STA_DUTY_TICKET_START_LIMIT_REACHED}
     */
    public void ensureDutyHasTicketStartsLeft(Duty duty, UUID runId, long startsInWindow) {
        if (startsInWindow < duty.getMaxTicketStartsPerWeek()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentRunExceptionLogConstant.DUTY_TICKET_START_LIMIT_REACHED, runId, duty.getId(), startsInWindow);
        throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_TICKET_START_LIMIT_REACHED);
    }

    /**
     * Purpose:
     * Tells whether the organization of a duty is active.
     *
     * Bigger picture:
     * A daily start has no signed-in person whose access was checked, so the state of the organization is checked
     * here. A deleted organization has no status and counts as not active.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param status the status of the duty's organization, null when the organization is gone
     * @param duty   the duty, named in the log
     * @return true only for {@link OrganizationStatus#ACTIVE}; false otherwise, which is logged
     */
    public boolean isOrganizationOfDutyActive(OrganizationStatus status, Duty duty) {
        // Only an active organization gets runs.
        if (status == OrganizationStatus.ACTIVE) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentRunServiceLogConstant.ORGANIZATION_OF_DUTY_NOT_ACTIVE, duty.getOrganizationId(), duty.getId());
        return false;
    }

    /**
     * Purpose:
     * Tells whether the daily start of a duty is due and not settled yet.
     *
     * Bigger picture:
     * A start that was missed stays due until the UTC day ends, and never on a later day. The settled day keeps a
     * second start away, also when two servers ask at the same moment, as long as the duty was read under its lock.
     * On a duty read without its lock the answer is only a preselection: ask again under the lock before a start.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-30
     * @param duty     the duty as stored now
     * @param nowInUtc the present day and time in UTC, the zone of the duty's start time and days
     * @return true when the duty must start today and has not yet; false otherwise, which is logged
     */
    public boolean isDailyStartDue(Duty duty, LocalDateTime nowInUtc) {
        LocalDate today = nowInUtc.toLocalDate();
        // An active duty is due from its first day on, once its start time has come and while today is not settled.
        if (duty.getStatus() == DutyStatus.ACTIVE
                && duty.getDueFrom() != null && !duty.getDueFrom().isAfter(today)
                && !nowInUtc.toLocalTime().isBefore(duty.getStartTime())
                && (duty.getLastRunDay() == null || duty.getLastRunDay().isBefore(today))) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.DAILY_START_NOT_DUE,
                duty.getOrganizationId(), duty.getId());
        return false;
    }

    /**
     * Purpose:
     * Tells whether a duty may get one more run today.
     *
     * Bigger picture:
     * Every run costs an agent session, so a person sets on the duty how many it may have in one day.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param duty         the duty
     * @param runsOfTheDay the runs the duty already has today, in any state
     * @return true while the duty has fewer runs than its daily maximum; false otherwise, which is logged
     */
    public boolean isDailyRunLeft(Duty duty, long runsOfTheDay) {
        // One more run still fits in the maximum of the day.
        if (runsOfTheDay < duty.getMaxRunsPerDay()) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.DAILY_RUNS_USED,
                duty.getOrganizationId(), duty.getId());
        return false;
    }

    /**
     * Purpose:
     * Tells whether a duty has no run that is still open.
     *
     * Bigger picture:
     * A duty works on one run at a time, so a new daily run waits until the last one has ended.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param duty     the duty, named in the log
     * @param openRuns the runs of the duty that are queued or running
     * @return true when the duty has no open run; false otherwise, which is logged
     */
    public boolean isDutyWithoutOpenRun(Duty duty, List<AgentRun> openRuns) {
        // Nothing of this duty is waiting or at work.
        if (openRuns.isEmpty()) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.DUTY_HAS_OPEN_RUN,
                duty.getOrganizationId(), duty.getId());
        return false;
    }

    /**
     * Purpose:
     * Tells whether the agent of a duty can be started now.
     *
     * Bigger picture:
     * A run spends a session of the agent's owner. An agent without an owner it can run for gets no run, because
     * nobody would answer for it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param ownerUserId the person the agent would run for, null when the agent can not be started
     * @param duty        the duty, named in the log with its agent
     * @return true when there is a person the agent runs for; false otherwise, which is logged
     */
    public boolean isAgentOfDutyStartable(UUID ownerUserId, Duty duty) {
        // The agent has an owner to run for.
        if (ownerUserId != null) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.AGENT_OF_DUTY_NOT_STARTABLE,
                duty.getOrganizationId(), duty.getId(), duty.getAgentUserId());
        return false;
    }

    /**
     * Purpose:
     * Tells whether the UTC day that ended is still to be checked for a duty.
     *
     * Bigger picture:
     * The named person of a duty hears about a day without a run at most once, so a day that was checked is not
     * checked again. A duty that was never checked, or whose checked day was cleared, counts as unchecked.
     * On a duty read without its lock the answer is only a preselection: another server can check the same day at
     * the same moment, so ask again under the lock before the day is settled.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param duty  the duty as stored now
     * @param today the present day in UTC, the zone of the duty's days
     * @return true when the duty is at work and yesterday is not checked yet; false otherwise, which is logged
     */
    public boolean isEndedDayUnchecked(Duty duty, LocalDate today) {
        LocalDate yesterday = today.minusDays(1);
        // An active duty is looked at from its first day on, as long as its last checked day is before yesterday.
        if (duty.getStatus() == DutyStatus.ACTIVE
                && duty.getDueFrom() != null && !duty.getDueFrom().isAfter(today)
                && (duty.getLastCheckedDay() == null || duty.getLastCheckedDay().isBefore(yesterday))) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.ENDED_DAY_NOT_TO_CHECK,
                duty.getOrganizationId(), duty.getId(), today);
        return false;
    }

    /**
     * Purpose:
     * Tells whether a duty was due on a day and had no run on it.
     *
     * Bigger picture:
     * A day before the first due day of a new or restarted duty is no missed day. Both the settled day and the
     * number of runs are needed: a run queued in the last moment of a day can be stored with a creation time of the
     * next day, so the count misses it, while the last run day of the duty still names the right day.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param duty         the duty as stored now
     * @param day          the ended day in UTC
     * @param runsOfTheDay the runs of the duty created on that day, in any state
     * @return true when the duty was due on the day and had no run; false otherwise, which is logged
     */
    public boolean isDayWithoutRun(Duty duty, LocalDate day, long runsOfTheDay) {
        // The duty was due on the day, and neither its last run day nor the count shows a run.
        if (duty.getDueFrom() != null && !day.isBefore(duty.getDueFrom())
                && !day.equals(duty.getLastRunDay())
                && runsOfTheDay == 0) {
            return true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunServiceLogConstant.DAY_NOT_WITHOUT_RUN,
                duty.getOrganizationId(), duty.getId(), day, runsOfTheDay);
        return false;
    }

    /**
     * Purpose:
     * Ensures the ticket a duty run wants to start exists.
     *
     * Bigger picture:
     * The run names only the ticket, so the refusal names no board, unlike {@link #ensureTicketOnBoard}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param live     whether the ticket exists and is not deleted
     * @param runId    the duty run that asks for the start
     * @param ticketId the ticket to start
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_TICKET_NOT_FOUND}
     */
    public void ensureTicketToStartFound(boolean live, UUID runId, UUID ticketId) {
        if (live) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.DUTY_TICKET_TO_START_NOT_FOUND,
                runId, ticketId);
        throw new NotFoundException(ExceptionDomainSkillsError.AGW_TICKET_NOT_FOUND);
    }

    /**
     * Purpose:
     * Ensures the agent of the duty run created the ticket, and returns where the ticket comes from.
     *
     * Bigger picture:
     * A duty run may not put its agent on the work of a person or of another agent. A ticket that a system actor
     * made has no creator and is refused too.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param origin   where the ticket comes from, empty when the ticket is gone
     * @param dutyRun  the duty run that asks for the start
     * @param ticketId the ticket to start
     * @return the origin of the ticket
     * @throws ConflictException {@link ExceptionDomainSkillsError#STA_DUTY_TICKET_NOT_OF_RUN}
     */
    public AgentTicketOrigin ensureTicketMadeByAgentOfRun(Optional<AgentTicketOrigin> origin, AgentRun dutyRun,
                                                          UUID ticketId) {
        if (origin.isPresent() && dutyRun.getAgentUserId().equals(origin.get().createdByUserId())) {
            return origin.get();
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.DUTY_TICKET_NOT_MADE_BY_AGENT,
                dutyRun.getId(), ticketId);
        throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_TICKET_NOT_OF_RUN);
    }

    /**
     * Purpose:
     * Ensures the ticket never had an agent run, in any state.
     *
     * Bigger picture:
     * A duty run starts a ticket once, so it can not repeat work that ended or failed. This check goes before
     * {@link #ensureNewTicketOfDutyRun}: every started ticket has an assignee, so the other way round a second
     * request for the same ticket would only hear that the ticket is not a new one.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param newestRun the newest run of the ticket, empty when it never had one
     * @param runId     the duty run that asks for the start
     * @param ticketId  the ticket to start
     * @throws ConflictException {@link ExceptionDomainSkillsError#STA_DUTY_TICKET_HAS_RUN}
     */
    public void ensureTicketNeverHadRun(Optional<AgentRun> newestRun, UUID runId, UUID ticketId) {
        if (newestRun.isEmpty()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.DUTY_TICKET_HAD_RUN,
                runId, ticketId);
        throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_TICKET_HAS_RUN);
    }

    /**
     * Purpose:
     * Ensures the ticket was made during the duty run, never had an assignee and follows no earlier ticket.
     *
     * Bigger picture:
     * An older ticket may wait for a decision of a person, and a person who took an assignee off a ticket is not
     * overruled. A successor gets the creator of the ticket before it, so its creator does not prove that the
     * agent made it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param origin   where the ticket comes from
     * @param dutyRun  the duty run that asks for the start
     * @param ticketId the ticket to start
     * @throws ConflictException {@link ExceptionDomainSkillsError#STA_DUTY_TICKET_NOT_OF_RUN}
     */
    public void ensureNewTicketOfDutyRun(AgentTicketOrigin origin, AgentRun dutyRun, UUID ticketId) {
        if (dutyRun.getStartedAt() != null && !origin.createdAt().isBefore(dutyRun.getStartedAt())
                && !origin.everAssigned() && !origin.successor()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.DUTY_TICKET_NOT_NEW,
                dutyRun.getId(), ticketId);
        throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_TICKET_NOT_OF_RUN);
    }

    /**
     * Purpose:
     * Ensures the ticket a duty run wants to start is in {@link AgentTicketStage#TODO}.
     *
     * Bigger picture:
     * A ticket in any other stage is not ready for work, is already worked on or is done. The refusal has a code
     * of its own, because the duty run can go on after it, unlike after {@link #ensureTicketInTodo}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param ticket   the ticket as it is now, empty when it is gone
     * @param runId    the duty run that asks for the start
     * @param ticketId the ticket to start
     * @throws ConflictException {@link ExceptionDomainSkillsError#STA_DUTY_TICKET_NOT_TODO}
     */
    public void ensureTicketToStartInTodo(Optional<AgentTicketView> ticket, UUID runId, UUID ticketId) {
        if (ticket.isPresent() && ticket.get().stage() == AgentTicketStage.TODO) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.DUTY_TICKET_TO_START_NOT_TODO,
                runId, ticketId);
        throw new ConflictException(ExceptionDomainSkillsError.STA_DUTY_TICKET_NOT_TODO);
    }

    /**
     * Refuses the start of a run that waits for another ticket's build on the same files. Skills never fires
     * such a run, so only a session that read the run id elsewhere asks.
     *
     * @param run the run to start
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_WAITING}
     */
    public void ensureNotWaiting(AgentRun run) {
        if (run.getWaitingForTicketId() == null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_WAITING,
                run.getId(), run.getWaitingForTicketId());
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_WAITING,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_WAITING_FOR_TICKET_ID, run.getWaitingForTicketId().toString()));
    }

    /**
     * Refuses the start of a run from another session than the one its fire started, while the check is
     * required. Every session of an agent calls Skills with the same machine token, so without this a session
     * steered by text it read, such as a plan run's, could start the agent's queued build run as itself and then
     * push as that run, which {@link #isPushFromRunSession} would allow.
     *
     * The session reports its id as CLAUDE_CODE_REMOTE_SESSION_ID gives it ({@code cse_<id>}), while the fire
     * stored it as the routine API answered ({@code session_<id>}), so the two are compared in the fire's form.
     * That match rests on the Claude Code docs, so a start from another session is allowed and logged while
     * {@link com.korur.oba.apps.skills.agentwork.properties.AgentRunProperties#isRequireRunSession} is false; the
     * warning then shows whether the match holds on real fires before the setting is turned on.
     *
     * Every run of a ROUTINE agent is fired through its routine before a session may start it, so a run no fire
     * named a session for, such as one before its fire's answer is stored or one whose fire was rate limited,
     * failed or answered without a body, is refused like another session while the check is required; its own
     * warning shows whether fires store session ids at all. Its real session, if any, waits for the sweep's
     * refire. Oba runs an {@link AgentFlow#API} agent itself, without a routine, so no fire names a session for
     * its runs and none is refused. The logs name the run and the agent, never a session id.
     *
     * @param agent              the agent that asks, the run's own
     * @param run                the QUEUED run to start, with {@link AgentRun#getFiredSessionId()}
     * @param sessionId          the id the starting session reported
     * @param runSessionRequired whether a start from another session than the fired one is refused
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_NOT_FIRED_SESSION} naming the run, when
     *         another session asks, or no fire named one, while the check is required
     */
    public void ensureStartedByFiredSession(User agent, AgentRun run, String sessionId, boolean runSessionRequired) {
        // No fire names a session for the runs of an agent that Oba runs itself.
        if (agent.getAgentDetail().getFlow() == AgentFlow.API) {
            return;
        }
        // The session the run's fire started may start it.
        if (run.getFiredSessionId() != null && run.getFiredSessionId().equals(buildFiredSessionId(sessionId))) {
            return;
        }
        // A run no fire named a session for is logged apart from another session, so the logs show both.
        if (run.getFiredSessionId() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_WITHOUT_FIRED_SESSION,
                    run.getId(), run.getAgentUserId(), runSessionRequired);
        } else {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_FIRED_SESSION,
                    run.getId(), run.getAgentUserId(), runSessionRequired);
        }
        // While the check is not required, the start goes ahead and the warning above is all that remains.
        if (!runSessionRequired) {
            return;
        }
        throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_NOT_FIRED_SESSION,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * The session id in the form the routine API names it: {@code cse_<id>} becomes {@code session_<id>}, the
     * conversion the Claude Code docs give for the session's link. Any other id is returned as it is.
     */
    private static String buildFiredSessionId(String sessionId) {
        if (!sessionId.startsWith(AgentRunConstant.CLOUD_SESSION_ID_PREFIX)) {
            return sessionId;
        }
        return AgentRunConstant.FIRED_SESSION_ID_PREFIX
                + sessionId.substring(AgentRunConstant.CLOUD_SESSION_ID_PREFIX.length());
    }
}
