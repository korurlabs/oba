package com.korur.oba.apps.kazan.agentrun.validator;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunExceptionLogConstant;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanDecision;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.OrganizationConstant;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Refuses agent run requests: a second open run on a ticket, a ticket over its plan runs of the day,
 * a run of another agent, a start on a run that is not QUEUED or whose ticket is closed or whose agent
 * is busy, a session call on a run that is not RUNNING, a plan or a pull request report the run may
 * not make, and a retry with nothing to retry. Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class AgentRunValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the ticket has no QUEUED or RUNNING run, so a new run never competes with one on the
     * same branch.
     *
     * @param openRunExists whether the ticket has an open run
     * @param ticketId      the ticket
     * @param agentUserId   the agent a run was asked for
     * @throws ConflictException STA_AGENT_RUN_OPEN naming the ticket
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
     * @throws ConflictException STA_AGENT_RUN_OPEN naming the ticket when the index refused the run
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
     * Ensures the ticket created fewer PLAN runs in the window than it may.
     *
     * @param planRuns    the PLAN runs the ticket created in the window, in any state
     * @param maxPlanRuns the most it may create
     * @param retryAfter  how long until the oldest of them leaves the window
     * @param ticketId    the ticket
     * @param agentUserId the agent a run was asked for
     * @throws TooManyRequestsException GEN_API_004 naming the limit, with the wait before a retry
     */
    public void ensurePlanRunCapNotReached(long planRuns, int maxPlanRuns, Duration retryAfter, UUID ticketId,
                                           UUID agentUserId) {
        if (planRuns < maxPlanRuns) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_RUN_CAP_REACHED,
                ticketId, agentUserId, planRuns);
        throw new TooManyRequestsException(ExceptionApiError.TOO_MANY_REQUESTS,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString(),
                        AgentRunConstant.FIELD_PLAN_RUNS_PER_DAY, maxPlanRuns),
                retryAfter);
    }

    /**
     * Ensures the run belongs to the calling agent, so one agent's session never acts on another's run.
     *
     * @param run      the run
     * @param callerId the calling agent
     * @throws ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT naming the run
     */
    public void ensureRunOfCaller(AgentRun run, UUID callerId) {
        if (run.getAgentUserId().equals(callerId)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OF_ANOTHER_AGENT,
                run.getId(), callerId);
        throw new ForbiddenException(ExceptionDomainKazanError.SEC_AGENT_RUN_OF_ANOTHER_AGENT,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * @param runId          the run asked for
     * @param organizationId the organization of the caller
     * @return NOT_AGENT_RUN_FOUND naming the run, logged
     */
    public NotFoundException runNotFound(UUID runId, UUID organizationId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_FOUND,
                runId, organizationId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_AGENT_RUN_FOUND,
                Map.of(AgentRunConstant.FIELD_RUN_ID, runId.toString()));
    }

    /**
     * @param boardId  the board of the request
     * @param ticketId the ticket asked for
     * @return NOT_TICKET_FOUND naming the ticket, logged
     */
    public NotFoundException ticketNotInBoard(UUID boardId, UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.TICKET_NOT_IN_BOARD,
                boardId, ticketId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND,
                Map.of(AgentRunConstant.FIELD_BOARD_ID, boardId.toString(),
                        AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * @param run the run that is not QUEUED
     * @return STA_AGENT_RUN_NOT_QUEUED naming the run and its state, logged
     */
    public ConflictException notQueued(AgentRun run) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_QUEUED,
                run.getId(), run.getState());
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOT_QUEUED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_STATE, run.getState().name()));
    }

    /**
     * @param run the run whose ticket is gone, DONE or no longer assigned to its agent
     * @return STA_AGENT_RUN_TICKET_CLOSED naming the run, logged
     */
    public ConflictException ticketClosed(AgentRun run) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_TICKET_CLOSED,
                run.getId(), run.getTicketId());
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_TICKET_CLOSED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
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
     * Ensures the run is RUNNING: a session acts only on the run it started, and never on one that ended,
     * was cancelled or has not started yet.
     *
     * @param run the run
     * @throws ConflictException STA_AGENT_RUN_NOT_RUNNING naming the run and its state
     */
    public void ensureRunning(AgentRun run) {
        if (run.getState() == AgentRunState.RUNNING) {
            return;
        }
        throw notRunning(run);
    }

    /**
     * @param run the run that is not RUNNING
     * @return STA_AGENT_RUN_NOT_RUNNING naming the run and its state, logged
     */
    public ConflictException notRunning(AgentRun run) {
        return notRunning(run.getId(), run.getState());
    }

    /**
     * Ensures a run read again under its ticket's row lock is still RUNNING, so a call that passed the
     * first check is refused when an end committed before it took the lock.
     *
     * @param run         the run as first read
     * @param storedState the run's state as stored now
     * @throws ConflictException STA_AGENT_RUN_NOT_RUNNING naming the run and its stored state
     */
    public void ensureStillRunning(AgentRun run, AgentRunState storedState) {
        if (storedState == AgentRunState.RUNNING) {
            return;
        }
        throw notRunning(run.getId(), storedState);
    }

    /**
     * Ensures the agent runs fewer runs than it may before one more starts. The run stays QUEUED, and the
     * end of a running one fires the next.
     *
     * @param running        the agent's RUNNING runs, counted under its fire lock
     * @param maxBusyRuns    the most it may run at once
     * @param run            the run that asks to start
     * @throws ConflictException STA_AGENT_RUN_AGENT_BUSY naming the run and the limit
     */
    public void ensureAgentNotBusy(long running, int maxBusyRuns, AgentRun run) {
        if (running < maxBusyRuns) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_AGENT_BUSY,
                run.getId(), run.getAgentUserId(), running);
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_AGENT_BUSY,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_MAX_BUSY_RUNS, maxBusyRuns));
    }

    /**
     * Ensures a plan run that finishes has submitted a plan, so a ticket never waits for a decision on
     * a plan that does not exist.
     *
     * @param planSubmitted whether the run stored a plan version
     * @param run           the plan run
     * @throws ConflictException STA_AGENT_RUN_PLAN_NOT_SUBMITTED naming the run
     */
    public void ensurePlanSubmitted(boolean planSubmitted, AgentRun run) {
        if (planSubmitted) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_PLAN_NOT_SUBMITTED,
                run.getId());
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_PLAN_NOT_SUBMITTED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Ensures the run is a plan run: only a plan run proposes a plan, so a build or fix session cannot
     * replace the plan a person approved.
     *
     * @param run the run
     * @throws ConflictException STA_AGENT_RUN_NOT_PLAN_RUN naming the run and its kind
     */
    public void ensurePlanRun(AgentRun run) {
        if (run.getKind() == AgentRunKind.PLAN) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_PLAN_RUN,
                run.getId(), run.getKind());
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOT_PLAN_RUN,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_KIND, run.getKind().name()));
    }

    /**
     * @param ticketId the ticket a person asked to retry a run of
     * @return STA_AGENT_RUN_NOTHING_TO_RETRY naming the ticket, logged
     */
    public ConflictException nothingToRetry(UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOTHING_TO_RETRY,
                ticketId);
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOTHING_TO_RETRY,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * @param ticketId    the ticket a person asked to retry a run of
     * @param agentUserId the agent of the run to retry
     * @return VAL_AGENT_RUN_AGENT_NOT_STARTABLE naming the ticket and the agent, logged
     */
    public ValidationException agentNotStartable(UUID ticketId, UUID agentUserId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_AGENT_NOT_STARTABLE,
                ticketId, agentUserId);
        return new ValidationException(ExceptionDomainKazanError.VAL_AGENT_RUN_AGENT_NOT_STARTABLE,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString(),
                        AgentRunConstant.FIELD_AGENT_USER_ID, agentUserId.toString()));
    }

    /**
     * Ensures a plan targets a repository the organization allows agent runs in and returns it as the
     * allow list spells it, so every plan of one repository is stored under one name. GitHub names are
     * compared ignoring case, as GitHub does.
     *
     * @param run        the plan run
     * @param repository the repository the plan names, as "owner/name"
     * @param allowed    the repositories agent runs may work in
     * @return the repository as the allow list spells it
     * @throws ValidationException VAL_AGENT_RUN_REPOSITORY_NOT_ALLOWED naming the repository
     */
    public String ensureRepositoryAllowed(AgentRun run, String repository, List<String> allowed) {
        for (String listed : allowed) {
            if (listed != null && !listed.isBlank() && listed.trim().equalsIgnoreCase(repository.trim())) {
                return listed.trim();
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_REPOSITORY_NOT_ALLOWED,
                run.getId(), repository);
        throw new ValidationException(ExceptionDomainKazanError.VAL_AGENT_RUN_REPOSITORY_NOT_ALLOWED,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Ensures every file scope entry is a path or directory prefix inside the repository. The scope is
     * compared with other tickets' scopes to hold builds on shared files, so an entry that climbs out of
     * the repository or is spelled two ways would let two builds touch the same files.
     *
     * @param run   the plan run
     * @param paths the file scope
     * @throws ValidationException VAL_AGENT_PLAN_FILE_SCOPE_INVALID naming the first bad entry
     */
    public void ensureFileScope(AgentRun run, List<String> paths) {
        for (String path : paths) {
            if (!isRepositoryPath(path)) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        AgentRunExceptionLogConstant.PLAN_FILE_SCOPE_INVALID, run.getId());
                throw new ValidationException(ExceptionDomainKazanError.VAL_AGENT_PLAN_FILE_SCOPE_INVALID,
                        Map.of(AgentRunConstant.FIELD_PATH, path));
            }
        }
    }

    /**
     * Turns a store that failed on the version number of a ticket's plans into a conflict: another
     * version of the same ticket was stored between reading the last number and this store. Any other
     * failure is left to the caller, which re-throws it.
     *
     * @param exception the failure of the store
     * @param run       the plan run
     * @throws ConflictException STA_AGENT_PLAN_STORED_IN_PARALLEL naming the run
     */
    public void ensureNoParallelPlan(DataIntegrityViolationException exception, AgentRun run) {
        if (!violates(exception, Set.of(AgentRunConstant.PLAN_VERSION_UNIQUE_CONSTRAINT))) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_STORED_IN_PARALLEL,
                run.getId(), run.getTicketId());
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_PLAN_STORED_IN_PARALLEL,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * Ensures a run reports a pull request exactly when it is a build run: a build run opens one, and no
     * other run may link a pull request to the ticket.
     *
     * @param run            the run that finishes
     * @param pullRequestUrl the pull request it reports, null when none
     * @throws ValidationException VAL_AGENT_RUN_PULL_REQUEST_REPORT naming the run and its kind
     */
    public void ensurePullRequestReport(AgentRun run, String pullRequestUrl) {
        boolean reported = pullRequestUrl != null && !pullRequestUrl.isBlank();
        if (reported == (run.getKind() == AgentRunKind.BUILD)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_REPORT_INVALID,
                run.getId(), run.getKind());
        throw new ValidationException(ExceptionDomainKazanError.VAL_AGENT_RUN_PULL_REQUEST_REPORT,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_KIND, run.getKind().name()));
    }

    /**
     * @param run            the build run
     * @param pullRequestUrl the URL it reported
     * @return VAL_AGENT_RUN_PULL_REQUEST_URL_INVALID naming the URL, logged
     */
    public ValidationException pullRequestUrlInvalid(AgentRun run, String pullRequestUrl) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_URL_INVALID,
                run.getId());
        return new ValidationException(ExceptionDomainKazanError.VAL_AGENT_RUN_PULL_REQUEST_URL_INVALID,
                Map.of(AgentRunConstant.FIELD_PULL_REQUEST_URL, pullRequestUrl));
    }

    /**
     * Ensures the pull request is in the repository of the approved plan, compared ignoring case as
     * GitHub does, so a build never links work in a repository nobody approved.
     *
     * @param run        the build run
     * @param repository the pull request's repository, as "owner/name"
     * @param expected   the approved plan's repository
     * @throws ValidationException VAL_AGENT_RUN_PULL_REQUEST_REPOSITORY_MISMATCH naming both
     */
    public void ensurePullRequestRepository(AgentRun run, String repository, String expected) {
        if (repository.equalsIgnoreCase(expected)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentRunExceptionLogConstant.PULL_REQUEST_REPOSITORY_MISMATCH, run.getId(), repository, expected);
        throw new ValidationException(ExceptionDomainKazanError.VAL_AGENT_RUN_PULL_REQUEST_REPOSITORY_MISMATCH,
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
     * @throws ForbiddenException SEC_AGENT_RUN_PULL_REQUEST_FROM_FORK naming both
     */
    public void ensurePullRequestNotFromFork(AgentRun run, String headRepository, String repository) {
        if (headRepository != null && headRepository.equalsIgnoreCase(repository)) {
            return;
        }
        String reported = headRepository == null ? "" : headRepository;
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_FROM_FORK,
                run.getId(), reported, repository);
        throw new ForbiddenException(ExceptionDomainKazanError.SEC_AGENT_RUN_PULL_REQUEST_FROM_FORK,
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
     * @throws NotFoundException NOT_AGENT_RUN_OPEN_PULL_REQUEST_FOUND naming the repository and the state
     */
    public void ensurePullRequestOpen(AgentRun run, GithubPullRequestState state, String repository, int number) {
        if (state == GithubPullRequestState.OPEN || state == GithubPullRequestState.DRAFT) {
            return;
        }
        String reported = state == null ? "" : state.name();
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_NOT_OPEN,
                run.getId(), repository, number, reported);
        throw new NotFoundException(ExceptionDomainKazanError.NOT_AGENT_RUN_OPEN_PULL_REQUEST_FOUND,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository, AgentRunConstant.FIELD_STATE, reported));
    }

    /**
     * Ensures the pull request comes from the branch the brief named, as GitHub reports its head, so a
     * build cannot link a pull request a person opened from another branch.
     *
     * @param run      the build run
     * @param branch   the pull request's head branch, as GitHub reports it
     * @param expected the branch of the run's brief
     * @throws ValidationException VAL_AGENT_RUN_PULL_REQUEST_BRANCH_MISMATCH naming both
     */
    public void ensurePullRequestBranch(AgentRun run, String branch, String expected) {
        if (expected.equals(branch)) {
            return;
        }
        String reported = branch == null ? "" : branch;
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_BRANCH_MISMATCH,
                run.getId(), reported, expected);
        throw new ValidationException(ExceptionDomainKazanError.VAL_AGENT_RUN_PULL_REQUEST_BRANCH_MISMATCH,
                Map.of(AgentRunConstant.FIELD_BRANCH, reported, AgentRunConstant.FIELD_EXPECTED_BRANCH, expected));
    }

    /**
     * @param run            the build run
     * @param organizationId its organization, which does not own the GitHub integration
     * @return NOT_GITHUB_NOT_CONFIGURED, logged
     */
    public NotFoundException githubNotConfigured(AgentRun run, UUID organizationId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.GITHUB_NOT_CONFIGURED,
                run.getId(), organizationId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_GITHUB_NOT_CONFIGURED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * @param run        the build run
     * @param repository the repository the URL names, which the GitHub installation does not list, so it is
     *                   not a repository of the GitHub organization the installation belongs to
     * @return NOT_GITHUB_REPOSITORY_FOUND naming the repository, logged
     */
    public NotFoundException githubRepositoryNotFound(AgentRun run, String repository) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.GITHUB_REPOSITORY_NOT_FOUND,
                run.getId(), repository);
        return new NotFoundException(ExceptionDomainKazanError.NOT_GITHUB_REPOSITORY_FOUND,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * @param run        the build run
     * @param repository the repository the URL names
     * @param number     the pull request number the URL names
     * @return NOT_GITHUB_PULL_REQUEST_FOUND naming the URL's parts, logged
     */
    public NotFoundException pullRequestNotFound(AgentRun run, String repository, int number) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_NOT_FOUND,
                run.getId(), repository, number);
        return new NotFoundException(ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND,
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
     * @throws ConflictException STA_AGENT_PULL_REQUEST_ALREADY_LINKED naming the repository
     */
    public void ensurePullRequestNotLinked(DataIntegrityViolationException exception, AgentRun run,
                                           String repository, int number) {
        if (!violates(exception, AgentRunConstant.PULL_REQUEST_UNIQUE_CONSTRAINTS)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PULL_REQUEST_ALREADY_LINKED,
                run.getId(), repository, number);
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_PULL_REQUEST_ALREADY_LINKED,
                Map.of(AgentRunConstant.FIELD_REPOSITORY, repository));
    }

    private static boolean isRepositoryPath(String path) {
        if (path == null || path.isBlank() || path.length() > AgentRunConstant.MAX_FILE_SCOPE_PATH_LENGTH
                || path.startsWith(AgentRunConstant.PATH_SEPARATOR) || path.indexOf('\\') >= 0) {
            return false;
        }
        for (int index = 0; index < path.length(); index++) {
            if (Character.isISOControl(path.charAt(index))) {
                return false;
            }
        }
        // A trailing slash marks a directory prefix; every segment before it must name something.
        String trimmed = path.endsWith(AgentRunConstant.PATH_SEPARATOR) ? path.substring(0, path.length() - 1) : path;
        for (String segment : trimmed.split(AgentRunConstant.PATH_SEPARATOR, -1)) {
            if (segment.isEmpty() || AgentRunConstant.FORBIDDEN_PATH_SEGMENTS.contains(segment)) {
                return false;
            }
        }
        return true;
    }

    private static ConflictException openRun(UUID ticketId) {
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_OPEN,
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
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOT_RUNNING,
                Map.of(AgentRunConstant.FIELD_RUN_ID, runId.toString(), AgentRunConstant.FIELD_STATE, state.name()));
    }

    /**
     * @param planId   the plan version a person tried to decide
     * @param ticketId the ticket of the decision
     * @return a NotFoundException with NOT_AGENT_PLAN_FOUND
     */
    public NotFoundException planNotFound(UUID planId, UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_NOT_FOUND,
                planId, ticketId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_AGENT_PLAN_FOUND,
                Map.of(AgentRunConstant.FIELD_PLAN_ID, planId.toString(),
                        AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Refuses a decision on a version that is not the ticket's newest PROPOSED one, or not the version the
     * person read, so nobody approves or rejects a version an agent replaced while they read it.
     *
     * @param plan                the plan version, locked
     * @param versionNumber       the version number the person decided on
     * @param latestVersionNumber the ticket's highest version number
     * @throws ConflictException STA_AGENT_PLAN_NOT_LATEST_PROPOSED
     */
    public void ensureLatestProposed(AgentPlan plan, int versionNumber, int latestVersionNumber) {
        if (plan.getState() == AgentPlanState.PROPOSED && Objects.equals(plan.getVersionNumber(), versionNumber)
                && versionNumber == latestVersionNumber) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_NOT_LATEST_PROPOSED,
                plan.getId(), plan.getState(), versionNumber, latestVersionNumber);
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_PLAN_NOT_LATEST_PROPOSED,
                Map.of(AgentRunConstant.FIELD_PLAN_ID, plan.getId().toString(),
                        AgentRunConstant.FIELD_STATE, plan.getState().name(),
                        AgentRunConstant.FIELD_LATEST_VERSION_NUMBER, String.valueOf(latestVersionNumber)));
    }

    /**
     * Refuses a rejection without a comment: the comment is what the next plan run reads to do better.
     *
     * @param planId   the plan version
     * @param decision the decision
     * @param comment  the trimmed comment, nullable
     * @throws ValidationException VAL_AGENT_PLAN_REJECTION_COMMENT_MISSING
     */
    public void ensureRejectionComment(UUID planId, AgentPlanDecision decision, String comment) {
        if (decision != AgentPlanDecision.REJECT || (comment != null && !comment.isEmpty())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_REJECTION_COMMENT_MISSING,
                planId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_AGENT_PLAN_REJECTION_COMMENT_MISSING,
                Map.of(AgentRunConstant.FIELD_PLAN_ID, planId.toString()));
    }

    /**
     * @param organizationId the organization
     * @param userId         the person who tried to decide
     * @param role           their role in the organization, null when they are no member
     * @return a ForbiddenException with INCORRECT_ROLE that names ADMIN as the required role
     */
    public ForbiddenException notApprover(UUID organizationId, UUID userId, OrganizationMemberRole role) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.DECIDER_NOT_APPROVER,
                organizationId, userId, role);
        return new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of(OrganizationConstant.FIELD_REQUIRED_ROLE, OrganizationMemberRole.ADMIN.name()));
    }

    /**
     * Refuses a person's Start on a ticket that is not in TODO: a plan is made before the work begins.
     *
     * @param ticketId the ticket
     * @param status   its status
     * @throws ConflictException STA_AGENT_RUN_TICKET_NOT_TODO
     */
    public void ensureTicketInTodo(UUID ticketId, TicketStatus status) {
        if (status == TicketStatus.TODO) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_TICKET_NOT_TODO,
                ticketId, status);
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_TICKET_NOT_TODO,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * @param ticketId the ticket a person pressed Start on
     * @return a ConflictException with STA_AGENT_RUN_PLAN_APPROVED
     */
    public ConflictException planApproved(UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_PLAN_APPROVED, ticketId);
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_PLAN_APPROVED,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Refuses the start of a run that waits for another ticket's build on the same files. Kazan never fires
     * such a run, so only a session that read the run id elsewhere asks.
     *
     * @param run the run to start
     * @throws ConflictException STA_AGENT_RUN_WAITING
     */
    public void ensureNotWaiting(AgentRun run) {
        if (run.getWaitingForTicketId() == null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_WAITING,
                run.getId(), run.getWaitingForTicketId());
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_WAITING,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_WAITING_FOR_TICKET_ID, run.getWaitingForTicketId().toString()));
    }

    /**
     * @param ticketId    the ticket whose review a person sent
     * @param commentKind the kind of the named comment
     * @param commentId   the ID of the named comment; with the kind it names no counting comment
     * @return a ValidationException with VAL_AGENT_REVIEW_COMMENT_NOT_COUNTING
     */
    public ValidationException commentNotCounting(UUID ticketId, AgentReviewCommentKind commentKind,
                                                  Long commentId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.REVIEW_COMMENT_NOT_COUNTING,
                ticketId, commentKind, commentId);
        return new ValidationException(ExceptionDomainKazanError.VAL_AGENT_REVIEW_COMMENT_NOT_COUNTING,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString(),
                        AgentRunConstant.FIELD_COMMENT_KIND, commentKind.name(),
                        AgentRunConstant.FIELD_COMMENT_ID, String.valueOf(commentId)));
    }

    /**
     * @param ticketId the ticket whose review a person sent
     * @param fixRuns  the fix runs the pull request may have
     * @return a ConflictException with STA_AGENT_PULL_REQUEST_FIX_RUNS_USED
     */
    public ConflictException fixRunsUsed(UUID ticketId, int fixRuns) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.FIX_RUNS_USED,
                ticketId, fixRuns);
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_PULL_REQUEST_FIX_RUNS_USED,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString(),
                        AgentRunConstant.FIELD_FIX_RUNS, String.valueOf(fixRuns)));
    }

    /**
     * @param ticketId the done ticket
     * @return a ConflictException with STA_AGENT_TICKET_DONE
     */
    public ConflictException ticketDone(UUID ticketId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.TICKET_DONE, ticketId);
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_TICKET_DONE,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }
}
