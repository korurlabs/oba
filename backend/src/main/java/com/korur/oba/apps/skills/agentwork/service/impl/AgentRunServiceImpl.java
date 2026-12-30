package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentWorkflowServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.skills.agentwork.dto.internal.FileScopeOverlapInternal;
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireText;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFinishRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPushAllowanceReason;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.skills.agentwork.helper.AgentDutyRunNoticeRequester;
import com.korur.oba.apps.skills.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketOrDutyLock;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.skills.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.skills.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.skills.agentwork.listener.AgentRunFireListener;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.apps.skills.identity.entity.UserAuditEntry;
import com.korur.oba.apps.skills.identity.enums.UserAuditAction;
import com.korur.oba.apps.skills.identity.enums.UserAuditActorKind;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.UserAuditRecorder;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.apps.skills.plan.service.PlanService;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.service.AgentTicketAssigner;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Implementation of agent run write operations.
 *
 * A run is stored inside the transaction of the change that asks for it, so a refusal rolls that change
 * back, and fired only after the transaction commits, by {@link AgentRunFireListener}, so a session never
 * looks for a run that is not stored. Every change of a run's state is a conditional update of
 * {@link AgentRunRepository} that names the states it leaves, so a cancel that races a start or a fire is
 * never undone by a stale entity.
 */
@Service
@RequiredArgsConstructor
public class AgentRunServiceImpl implements AgentRunService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentTicketReader agentTicketReader;
    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentRunValidator agentRunValidator;
    private final PlanService planService;
    private final PlanQueryService planQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final AgentRunProperties agentRunProperties;
    private final AgentRoutineService agentRoutineService;
    private final AgentTicketLock agentTicketLock;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final LoggingService loggingService;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentRunMapper agentRunMapper;
    private final UserAccessHelper userAccessHelper;
    private final AgentValidator agentValidator;
    private final UserAuditRecorder userAuditRecorder;
    private final GithubClient githubClient;
    private final FileScopeOverlap fileScopeOverlap;
    private final AgentRunTicketReporter agentRunTicketReporter;
    private final AgentRunQueryService agentRunQueryService;
    private final UserQueryService userQueryService;
    private final DutyQueryService dutyQueryService;
    private final AgentRunTicketOrDutyLock agentRunTicketOrDutyLock;
    private final AgentDutyRunNoticeRequester agentDutyRunNoticeRequester;
    private final AgentTicketAssigner agentTicketAssigner;

    @Override
    @Transactional
    public Optional<AgentRun> queuePlanRun(UUID organizationId, UUID ticketId, UUID agentUserId, UserKind actorKind,
                                           UUID actorId) {
        // Record which agent an assignment asks to start on which ticket, and who assigned it, so a plan run
        // that did or did not start can be traced to the assignment.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_RUN_QUEUING,
                organizationId, ticketId, agentUserId, actorKind, actorId);
        // A change an agent made starts no agent, so agents cannot keep each other busy.
        boolean assignedByAPerson = agentRunValidator.isAssignedByAPerson(actorKind, organizationId, ticketId,
                agentUserId);
        // A plan run runs for the owner of an agent that may be started now.
        UUID ownerUserId = findOwnerOfAStartableAgent(assignedByAPerson, organizationId, ticketId, agentUserId);
        // A plan run plans a live ticket of the organization, read only when an agent may start.
        AgentTicketView ticketToPlan = findTicketToPlan(ownerUserId, organizationId, ticketId, agentUserId);
        // A person's assignment that starts no plan run for a reason they can act on gets that reason: the agent
        // cannot be started, the ticket is not in TODO, or its plan is already approved.
        String whyNoPlanRunStarts = findWhyNoPlanRunStarts(assignedByAPerson, ownerUserId, ticketToPlan,
                organizationId, ticketId, agentUserId);
        // The person who assigned the agent expected a plan run, so the agent tells them why none started.
        notifyTheAssignerWhenNoPlanRunStarts(whyNoPlanRunStarts, organizationId, ticketId, agentUserId, actorId);
        // Store the plan run in the assignment's transaction, so a refused or rolled-back assignment queues
        // nothing, and fire the agent after the commit.
        Optional<AgentRun> queuedRun = queuePlanRunForTheOwner(ticketToPlan, whyNoPlanRunStarts, organizationId,
                ticketId, agentUserId, ownerUserId);
        // Name the plan run the assignment queued, so an operator can trace the run back to its assignment.
        UUID queuedPlanRunId = selectQueuedPlanRunId(queuedRun);
        // Record whether the assignment queued a plan run, and which, to explain an agent that did or did not
        // start.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_RUN_QUEUED,
                organizationId, ticketId, agentUserId, queuedRun.isPresent(), queuedPlanRunId);
        return queuedRun;
    }

    /** The plan run the assignment queued; null when it queued none. */
    private UUID selectQueuedPlanRunId(Optional<AgentRun> queuedRun) {
        AgentRun run = queuedRun.orElse(null);
        // A skipped assignment queued no run, so there is no run to name.
        if (run == null) {
            return null;
        }
        return run.getId();
    }

    /**
     * The owner an assigned agent's plan run runs for; null when the assignment was made by an agent or the agent
     * cannot be started now, which the validator logs.
     */
    private UUID findOwnerOfAStartableAgent(boolean assignedByAPerson, UUID organizationId, UUID ticketId,
                                            UUID agentUserId) {
        // An agent's assignment starts nothing, so the agent's owner is not looked up.
        if (!assignedByAPerson) {
            return null;
        }
        UUID ownerUserId = agentRoutineService.findFiringOwner(organizationId, agentUserId).orElse(null);
        // An agent that may be started now runs for its owner.
        if (agentRunValidator.isAssignedAgentStartable(ownerUserId, organizationId, ticketId, agentUserId)) {
            return ownerUserId;
        }
        return null;
    }

    /**
     * The live ticket a plan run would plan; null when no agent starts, or when the ticket is deleted or of
     * another organization, which the validator logs.
     */
    private AgentTicketView findTicketToPlan(UUID ownerUserId, UUID organizationId, UUID ticketId,
                                             UUID agentUserId) {
        // An assignment that starts no agent has nothing to plan, so the ticket is not read.
        if (ownerUserId == null) {
            return null;
        }
        AgentTicketView ticket = agentTicketReader.findLive(organizationId, ticketId).orElse(null);
        // A ticket that is deleted, or of another organization, has nothing to plan.
        if (!agentRunValidator.isTicketToPlanFound(ticket, organizationId, ticketId, agentUserId)) {
            return null;
        }
        return ticket;
    }

    /**
     * Why a person's assignment starts no plan run, as one of the NO_PLAN_RUN_REASON_* texts, with the link to
     * the ticket's agent runs where the person acts on it; null when a plan run starts, or when the skip is
     * nothing the person can act on: an agent's assignment, an API agent, which an assignment never starts, or a
     * deleted ticket. The validator logs each skip.
     */
    private String findWhyNoPlanRunStarts(boolean assignedByAPerson, UUID ownerUserId, AgentTicketView ticketToPlan,
                                          UUID organizationId, UUID ticketId, UUID agentUserId) {
        // An agent's assignment starts nothing and tells nobody.
        if (!assignedByAPerson) {
            return null;
        }
        // An agent that cannot be started now has nothing to plan.
        if (ownerUserId == null) {
            User agent = userQueryService.findAgent(organizationId, agentUserId).orElse(null);
            // The assigner of an API agent expects no run; any other assigner expected a start and hears why
            // none came.
            if (agentRunValidator.isAssignerExpectingAPlanRun(agent)) {
                return AgentRunConstant.NO_PLAN_RUN_REASON_AGENT_NOT_STARTABLE;
            }
            return null;
        }
        // A deleted ticket has nothing to plan and nothing the assigner can act on.
        if (ticketToPlan == null) {
            return null;
        }
        // A plan run starts only from TODO, so the person must move the ticket there first.
        if (!agentRunValidator.isTicketInTodo(ticketToPlan, agentUserId)) {
            return String.format(AgentRunConstant.NO_PLAN_RUN_REASON_TICKET_NOT_TODO,
                    agentRunTicketReporter.ticketRunsUrl(ticketToPlan.boardId(), ticketId));
        }
        // An approved plan is built, not planned again; the person retries the build instead.
        if (!agentRunValidator.isTicketWaitingForAPlan(agentPlanReader.hasApproved(ticketId), ticketToPlan,
                agentUserId)) {
            return String.format(AgentRunConstant.NO_PLAN_RUN_REASON_PLAN_APPROVED,
                    agentRunTicketReporter.ticketRunsUrl(ticketToPlan.boardId(), ticketId));
        }
        return null;
    }

    /**
     * Tells the person who assigned the agent why no plan run started, through the ticket reporter; nothing when
     * a plan run starts or the skip is nothing the person can act on.
     */
    private void notifyTheAssignerWhenNoPlanRunStarts(String whyNoPlanRunStarts, UUID organizationId,
                                                      UUID ticketId, UUID agentUserId, UUID assignerUserId) {
        // Without a reason the person can act on, there is nothing to tell.
        if (whyNoPlanRunStarts == null) {
            return;
        }
        agentRunTicketReporter.notifyAssigner(organizationId, agentUserId, ticketId, assignerUserId,
                whyNoPlanRunStarts);
    }

    /**
     * Stores a QUEUED plan run for the owner and asks for the agent's fire after the commit; nothing when there
     * is no ticket to plan or a reason stops the plan run. A ticket with an open run, or without plan runs left
     * today, refuses the assignment. The store goes through {@link #storeQueued}, which every queue path shares,
     * so a run queued in parallel is refused the same way on each of them.
     */
    private Optional<AgentRun> queuePlanRunForTheOwner(AgentTicketView ticketToPlan, String whyNoPlanRunStarts,
                                                       UUID organizationId, UUID ticketId, UUID agentUserId,
                                                       UUID ownerUserId) {
        // A skipped assignment queues nothing.
        if (ticketToPlan == null || whyNoPlanRunStarts != null) {
            return Optional.empty();
        }
        // A ticket has one open run at a time and only a few plan runs a day, which bounds the sessions it spends.
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, agentUserId);
        agentRunValidator.ensurePlanRunLimitNotReached(ticketId, agentUserId,
                agentRunProperties.getMaxPlanRunsPerTicket(), agentRunProperties.getPlanRunWindow(),
                Instant.now(clock));
        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentUserId)
                .agentOwnerUserId(ownerUserId)
                .kind(AgentRunKind.PLAN)
                .build());
        // The agent is fired only after the commit, so its session never looks for a run that is not stored.
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(organizationId, agentUserId));
        return Optional.of(run);
    }

    @Override
    @Transactional
    public Optional<AgentRunFireClaim> claimNextFire(UUID organizationId, UUID agentUserId) {
        agentRunRepository.lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentUserId);
        Instant now = Instant.now(clock);
        long busy = agentRunRepository.countBusy(agentUserId, AgentRunState.RUNNING, AgentRunState.QUEUED,
                RoutineFireStatus.FIRED);
        if (busy >= agentRunProperties.getMaxBusyRunsPerAgent()) {
            return noRunToFire(organizationId, agentUserId, AgentRunServiceLogConstant.SKIP_AGENT_BUSY);
        }
        long fires = agentRunRepository.countByAgentUserIdAndFiredAtAfter(agentUserId,
                now.minus(agentRunProperties.getFireBudgetWindow()));
        if (fires >= agentRunProperties.getFireBudget()) {
            return noRunToFire(organizationId, agentUserId, AgentRunServiceLogConstant.SKIP_FIRE_BUDGET_USED);
        }

        // The query orders by age; the stable sort by kind keeps that order within a kind.
        List<AgentRun> queued = new ArrayList<>(
                agentRunRepository.findUnfiredQueued(organizationId, agentUserId, AgentRunState.QUEUED));
        queued.sort(Comparator.comparingInt((AgentRun run) -> AgentRunConstant.FIRE_ORDER.indexOf(run.getKind())));
        for (AgentRun run : queued) {
            // Only a duty run has a duty, and that duty decides whether the run may still fire.
            Duty duty = findDutyOfDutyRun(run);
            // Only a ticket run has a ticket, and the fire text names it.
            AgentTicketView ticket = findTicketOfTicketRun(run);
            // A duty that was stopped, paused, given to another agent or removed no longer wants its waiting run.
            if (isDutyRunNoLongerWanted(run, duty)) {
                cancel(run, selectDutyCancelReason(duty));
                continue;
            }
            // A ticket run without a live ticket has no work left. A duty run never has a ticket and passes.
            if (isTicketOfTicketRunGone(run, ticket)) {
                cancel(run, AgentRunConstant.REASON_TICKET_DELETED);
                continue;
            }
            if (!workflowReleasedOrFail(run, duty)) {
                continue;
            }
            // Only a claim sets fired_at, and the claims of one agent wait for its fire lock, so a claim that
            // updates no row means the run left QUEUED after the list was read: another transaction ended it,
            // such as a ticket change or a person's cancel. An ended run must not fire, so the next one gets
            // the turn.
            if (agentRunRepository.claimForFire(run.getId(), AgentRunState.QUEUED, now) == 0) {
                continue;
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_CLAIMED_FOR_FIRE,
                    organizationId, agentUserId, run.getId(), run.getKind());
            return Optional.of(new AgentRunFireClaim(run.getId(), buildFireText(run, ticket)));
        }
        return noRunToFire(organizationId, agentUserId, AgentRunServiceLogConstant.SKIP_NOTHING_QUEUED);
    }

    @Override
    @Transactional
    public void recordFire(UUID runId, RoutineFireResult result) {
        // A refused secret stays refused until an ADMIN rotates it, so the run ends now instead of waiting
        // for a refire that would meet the same answer. That end takes the ticket row or the duty row first, so
        // it is taken here, before the record takes the run row.
        boolean refused = result.status() == RoutineFireStatus.UNAUTHORIZED;
        if (refused) {
            agentRunRepository.findById(runId)
                    .ifPresent((AgentRun run) -> agentRunTicketOrDutyLock.lockBeforeTheRun(run));
        }
        agentRunRepository.recordFire(runId, result.status(), result.sessionId(), result.sessionUrl(),
                Instant.now(clock));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FIRE_RECORDED,
                runId, result.status(), result.httpStatus());
        if (refused) {
            failClaimedRun(runId, AgentRunConstant.REASON_FIRE_UNAUTHORIZED, AgentRunConstant.COMMENT_FIRE_UNAUTHORIZED);
        }
    }

    @Override
    @Transactional
    public void failUnfireable(UUID runId) {
        failClaimedRun(runId, AgentRunConstant.REASON_FIRE_SKIPPED, AgentRunConstant.COMMENT_FIRE_SKIPPED);
    }

    /**
     * Keeps the cancel of a run whose ticket closed or whose duty no longer wants it: the refusal tells the
     * session to stop, and the run must not stay QUEUED for the next pickup.
     *
     * The locks are taken in one order: the agent's fire lock, which a fire claim also takes, then the
     * ticket row, as a ticket update does before it cancels the ticket's runs, or the duty row of a duty run,
     * then the run row through the conditional update. So the RUNNING count read under the fire lock holds
     * until the commit, and a start never waits on a ticket update that waits on the start's run.
     */
    @Override
    @Transactional(noRollbackFor = ConflictException.class)
    public AgentRun start(User agent, UUID runId, String sessionId, String sessionUrl, Integer releaseNumber) {
        AgentRun run = runOfAgent(agent, runId);
        UUID organizationId = run.getOrganizationId();
        if (run.getState() != AgentRunState.QUEUED) {
            throw agentRunValidator.notQueued(run);
        }
        agentRunValidator.ensureNotWaiting(run);
        // Every session of the agent holds the same token, so only the session the fire started may take the run,
        // once the setting requires it.
        agentRunValidator.ensureStartedByFiredSession(agent, run, sessionId, agentRunProperties.isRequireRunSession());

        agentRunRepository.lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agent.getId());
        // A change of the duty that is being saved is waited for, so the check below sees it.
        lockDutyOfDutyRun(run);
        // Read the duty for the first time only after its lock, because a loaded duty is not refreshed.
        Duty duty = findDutyOfDutyRun(run);
        // A duty that was stopped, paused, given to another agent or removed no longer wants the run.
        if (isDutyRunNoLongerWanted(run, duty)) {
            cancel(run, selectDutyCancelReason(duty));
            throw agentRunValidator.dutyNotWanted(run);
        }
        // Only a ticket run has a ticket, and its row is held until the run has started.
        AgentTicketView ticket = lockAndFindTicketOfTicketRun(run);
        // A ticket that is gone, done or no longer the agent's has no work left for the run.
        if (isTicketOfTicketRunClosed(run, ticket)) {
            cancel(run, AgentRunConstant.REASON_TICKET_CLOSED);
            throw agentRunValidator.ticketClosed(run);
        }
        // Only RUNNING runs count: the run being started is fired and QUEUED, so counting fired runs too
        // would count it against itself.
        agentRunValidator.ensureAgentNotBusy(
                agentRunRepository.countByAgentUserIdAndState(agent.getId(), AgentRunState.RUNNING),
                agentRunProperties.getMaxBusyRunsPerAgent(), run);
        // The session follows a workflow file, so a run whose release does not deliver it ends as failed.
        agentRunValidator.ensureWorkflowPublished(workflowReleasedOrFail(run, duty), run,
                selectWorkflowName(run, duty));

        ServedText served = servedTextOf(run, ticket);
        Instant now = Instant.now(clock);
        int started = agentRunRepository.start(runId, AgentRunState.QUEUED, AgentRunState.RUNNING, now,
                now.plus(agentRunProperties.deadlineOf(run.getKind())), sessionId, sessionUrl, served.title(),
                served.description(), served.sha256(), releaseNumber);
        if (started == 0) {
            // Another start or a cancel came first; the update cleared the loaded run, so read it again.
            throw agentRunValidator.notQueued(agentRunRepository.findById(runId).orElse(run));
        }

        agentRunTicketReporter.move(organizationId, run.getTicketId(), agent.getId(),
                AgentRunConstant.STATUSES_LEFT_ON_START, AgentTicketStage.IN_PROGRESS);
        // The agent's daily update card shows what the started run does: plan, build or fix.
        agentRunTicketReporter.reportPhase(organizationId, run.getTicketId(), agent.getId(),
                AgentRunConstant.PHASE_OF_STARTED_RUN_KIND.get(run.getKind()));
        AgentRun startedRun = agentRunRepository.findById(runId)
                .orElseThrow(() -> agentRunValidator.runNotFound(runId, organizationId));
        recordStart(agent, startedRun);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_STARTED,
                runId, agent.getId(), run.getKind(), sessionId);
        return startedRun;
    }

    @Override
    @Transactional
    public AgentPlanVersionResponse submitPlan(User agent, UUID runId, AgentPlanSubmitRequest request) {
        // Record which agent submits a plan for which run, so a plan that was or was not stored can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_SUBMITTING,
                runId, agent.getId());
        // An agent submits a plan only for a run of its own, in its own organization.
        AgentRun run = runOfAgent(agent, runId);
        // Only a plan run proposes a plan, so a build or fix session cannot replace the plan a person approved.
        agentRunValidator.ensurePlanRun(run);
        // A session acts only on a run that is running, never on one that ended or has not started yet.
        agentRunValidator.ensureRunning(run);
        // The plan must name an ACTIVE repository of the organization's Skills list, where agent runs are allowed.
        RepositoryResponse repository = agentRunValidator.ensureRepositoryAllowed(run, request.repository(),
                findListedRepository(run.getOrganizationId(), request.repository()));
        // Any live machine token adds a repository to the Skills list by recording a session in it, the agent's
        // own token included, so the list alone would let an agent widen where it may change code. The
        // repositories of the GitHub App installation are chosen by an organization Owner on GitHub, so a plan
        // must also name one of those, and it keeps the name as the installation spells it, the name its pull
        // requests carry.
        String repositoryFullName = findInstalledRepository(run, repository.remoteUrl()
                .substring(repository.remoteUrl().indexOf(AgentRunConstant.REPOSITORY_SEPARATOR) + 1)).fullName();
        // Other tickets' builds wait on the files a plan names, so every entry must be a clean path inside the
        // repository.
        agentRunValidator.ensureFileScope(run, request.fileScope());
        // A person's cancel, a session's fail or finish and a ticket change end a run only while they hold
        // its ticket row. Under that row the run's stored state holds until this submit commits, so a run
        // ended since the first read stores no version. A ticket gone now cancelled the run with it. The
        // ticket row is taken before the plan row, as every writer of the ticket's agent plan does.
        agentRunValidator.ensureTicketOpen(agentTicketLock.lock(run.getOrganizationId(), run.getTicketId()), run);
        // Under the ticket row, read the run again: a run that ended since the first read stores no version.
        agentRunValidator.ensureStillRunning(run, agentRunRepository.findStateById(run.getId()));
        // The plan is filed under the ticket's title, so the ticket must still be live.
        AgentTicketView ticket = agentRunValidator.ensureTicketOpen(
                agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId()), run);
        // A person chose the repository a duty works in, so a ticket a duty started is planned only there.
        ensureRepositoryOfTheStartingDuty(run, repository);
        // A ticket worked without a pull request (a drill, an incident with a playbook) may change no file.
        agentRunValidator.ensureFileScopeGiven(run, request.fileScope(), ticket.withoutPullRequest());

        // The plan names the repository the build will change, so Skills lists the plan under it.
        UUID repositoryId = repository.id();
        // Read the ticket's newest plan before this one is added, to tell whether this one replaces a plan
        // still waiting for a decision.
        AgentPlanVersionView previous = agentPlanReader.findLatest(run.getTicketId()).orElse(null);
        // Read whether this run stored a plan before, while the ticket row is held so a parallel submit of the
        // same run cannot slip past it: the deciders hear only of a run's first plan.
        boolean runHadAPlan = agentPlanVersionRepository.existsByRunId(run.getId());
        // Add the plan as the newest version of the ticket's plan in Skills, where people review it.
        PlanVersion planVersion = planService.submitAgentVersion(run.getOrganizationId(), run.getTicketId(),
                run.getAgentUserId(), repositoryId, ticket.title(), request.content());
        // Keep what the build needs next to the version: the run, the repository and the files it may change.
        AgentPlanVersion version = storePlanVersion(run, AgentPlanVersion.builder()
                .organizationId(run.getOrganizationId())
                .ticketId(run.getTicketId())
                .agentUserId(run.getAgentUserId())
                .runId(run.getId())
                .planId(planVersion.getPlanId())
                .planVersionId(planVersion.getId())
                .versionNumber(planVersion.getNumber())
                .repositoryFullName(repositoryFullName)
                .ticketSha256(run.getServedSha256())
                .fileScope(request.fileScope().toArray(new String[0]))
                .build());

        // The plan waits for a decision: say so on the ticket, and on a run's first plan tell the people who may
        // decide it directly, because a ticket comment alone reaches nobody.
        String planWaiting = String.format(AgentRunConstant.COMMENT_PLAN_WAITING, version.getVersionNumber(),
                planQueryService.getPlanPageUrl(version.getPlanId()));
        // Write the waiting text on the ticket in the agent's name, for every plan the run submits.
        agentRunTicketReporter.comment(run.getOrganizationId(), agent.getId(), run.getTicketId(), planWaiting);
        // Tell the people who may approve or reject the plan, only for the run's first plan, so a looping session
        // does not post a notice for every plan it writes.
        notifyTheDecidersOfTheRunsFirstPlan(runHadAPlan, run, agent, planWaiting);
        // A plan still waiting for a decision is replaced by this one, which the log notes.
        boolean waitingPlanReplaced = isWaitingPlanReplaced(previous);
        // Record the stored version, to trace the decision that follows to it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_SUBMITTED,
                runId, run.getTicketId(), version.getPlanId(), version.getVersionNumber(), waitingPlanReplaced);
        // Show the session the new version, open for review.
        return agentRunMapper.toPlanVersionResponse(new AgentPlanVersionView(version, planVersion.getContent(),
                planVersion.getContentSha256(), PlanReviewState.OPEN, null, List.of()));
    }

    /**
     * Refuses a plan outside the repository of the duty that started the work on the run's ticket. The duty is found
     * by the ticket and not by the run, so a later plan run of the ticket is held to it too. The caller holds the
     * ticket row and a duty row is always locked before a ticket row, so the duty is read without a lock.
     */
    private void ensureRepositoryOfTheStartingDuty(AgentRun run, RepositoryResponse repository) {
        // Record which run's plan is checked, for which ticket and repository.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.STARTING_DUTY_CHECKING,
                run.getId(), run.getTicketId(), repository.id());
        UUID startingDutyId = agentRunRepository.findStartingDutyId(run.getOrganizationId(), run.getTicketId())
                .orElse(null);
        // A ticket no duty started may be planned in any repository agents may work in, so no duty is read.
        if (startingDutyId != null) {
            agentRunValidator.ensureRepositoryOfStartingDuty(run, repository, startingDutyId,
                    dutyQueryService.findDuty(run.getOrganizationId(), startingDutyId));
        }
        // Record the duty the plan was held to, null for a ticket no duty started.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.STARTING_DUTY_CHECKED,
                run.getId(), startingDutyId);
    }

    /**
     * Tells the people who may decide the plan that it waits for them, only for the run's first plan: a later
     * plan of the same run replaces the one on the plan page they already got a link to.
     */
    private void notifyTheDecidersOfTheRunsFirstPlan(boolean runHadAPlan, AgentRun run, User agent,
                                                     String planWaiting) {
        // The deciders already have the link to the plan page, which shows the run's newest plan.
        if (runHadAPlan) {
            return;
        }
        agentRunTicketReporter.notifyDeciders(run.getOrganizationId(), agent.getId(), run.getTicketId(),
                planWaiting);
    }

    /**
     * Whether a new plan version replaces one still waiting for a decision: the ticket's newest version before
     * it was OPEN.
     *
     * @param previous the ticket's newest version before the new one; null when the ticket had none
     */
    private boolean isWaitingPlanReplaced(AgentPlanVersionView previous) {
        // A ticket's first plan replaces nothing.
        if (previous == null) {
            return false;
        }
        return previous.reviewState() == PlanReviewState.OPEN;
    }

    @Override
    @Transactional
    public AgentRunResponse finish(User agent, UUID runId, AgentRunFinishRequest request) {
        AgentRun run = runOfAgent(agent, runId);
        agentRunValidator.ensureRunning(run);
        String pullRequestUrl = request == null || request.pullRequestUrl() == null ? null
                : request.pullRequestUrl().trim();
        boolean pullRequestReported = pullRequestUrl != null && !pullRequestUrl.isBlank();
        boolean buildWithoutPullRequest = run.getKind() == AgentRunKind.BUILD && !pullRequestReported
                && isTicketWithoutPullRequest(run);
        agentRunValidator.ensurePullRequestReport(run, pullRequestUrl, buildWithoutPullRequest);
        if (run.getKind() == AgentRunKind.PLAN) {
            agentRunValidator.ensurePlanSubmitted(agentPlanVersionRepository.existsByRunId(runId), run);
        }
        // GitHub is read before any row is locked, so no ticket change waits while GitHub answers.
        PullRequestOnGithub pullRequest = run.getKind() == AgentRunKind.BUILD && pullRequestReported
                ? readPullRequest(run, pullRequestOf(run, pullRequestUrl))
                : null;

        agentRunTicketOrDutyLock.lockBeforeTheRun(run);
        if (pullRequest != null) {
            linkPullRequest(run, pullRequest);
        }
        endForCall(run, AgentRunState.SUCCEEDED, null, null, AgentRunConstant.RUNNING_STATES);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FINISHED,
                runId, run.getTicketId(), run.getAgentUserId(), run.getKind());
        if (buildWithoutPullRequest) {
            moveProcedureTicketToReview(run);
        }
        // A person may decide on the version while its plan run still runs; the decision then waited for
        // this end, so it is queued now, under the ticket row this finish holds.
        if (run.getKind() == AgentRunKind.PLAN && run.getTicketId() != null) {
            agentPlanReader.findLatest(run.getTicketId())
                    .ifPresent((AgentPlanVersionView plan) -> queueDecision(plan, false));
        }
        return buildResponseWithoutSessionLink(run);
    }

    @Override
    @Transactional
    public AgentRunResponse fail(User agent, UUID runId, AgentRunFailRequest request) {
        AgentRun run = runOfAgent(agent, runId);
        agentRunValidator.ensureRunning(run);

        agentRunTicketOrDutyLock.lockBeforeTheRun(run);
        endForCall(run, AgentRunState.FAILED, request.reason(), request.detail(), AgentRunConstant.RUNNING_STATES);
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FAILED_BY_SESSION,
                runId, run.getTicketId(), run.getAgentUserId(), request.reason());
        agentDutyRunNoticeRequester.requestNoticeOfDutyRun(run, AgentDutyRunFailure.FAILED);
        String sessionUrl = run.getSessionUrl() == null ? AgentRunConstant.NO_SESSION_URL : run.getSessionUrl();
        reportFailure(run, String.format(AgentRunConstant.COMMENT_RUN_FAILED, run.getKind(), request.reason(),
                sessionUrl));
        return buildResponseWithoutSessionLink(run);
    }

    @Override
    @Transactional
    public AgentRunResponse retry(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        // A run spends its owner's session usage and acts on the repository, so only a person retries one.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        AgentTicketView ticket = ticketOfBoard(organizationId, boardId, ticketId);
        AgentRun last = newestRunToRetry(ticketId);
        // A retry queues the same agent again, on its owner's session usage.
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, List.of(last.getAgentUserId()));
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, last.getAgentUserId());
        agentRunValidator.ensureRetryable(ticket.stage(), last, ticketId);
        // Work after a plan is built on the plan a person approved, never on one that lost its approval.
        agentRunValidator.ensurePlanStillApproved(last,
                Optional.ofNullable(last.getPlanId()).flatMap(agentPlanReader::findApproved), ticketId);
        UUID ownerUserId = agentRunValidator.ensureAgentStartable(isAssignee(ticket, last.getAgentUserId())
                ? agentRoutineService.findFiringOwner(organizationId, last.getAgentUserId())
                : Optional.empty(), ticketId, last.getAgentUserId());
        if (last.getKind() == AgentRunKind.PLAN) {
            agentRunValidator.ensurePlanRunLimitNotReached(ticketId, last.getAgentUserId(),
                    agentRunProperties.getMaxPlanRunsPerTicket(), agentRunProperties.getPlanRunWindow(),
                    Instant.now(clock));
        }

        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(last.getAgentUserId())
                .agentOwnerUserId(ownerUserId)
                .kind(last.getKind())
                .planId(last.getPlanId())
                .build());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(organizationId, last.getAgentUserId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_RETRIED,
                organizationId, ticketId, last.getAgentUserId(), last.getId(), run.getId(), run.getKind(), user.getId());
        return agentRunMapper.toResponse(run);
    }

    @Override
    @Transactional
    public void queueAfterDecision(UUID organizationId, UUID ticketId, UUID planId) {
        // The ticket row is taken before the plan is read, so a plan run's submit or finish, which take it
        // too, cannot change the versions or the open run between the read and the queue.
        if (!agentTicketLock.lock(organizationId, ticketId)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_SKIPPED,
                    planId, ticketId, AgentRunServiceLogConstant.SKIP_TICKET_DONE);
            return;
        }
        agentPlanReader.find(planId)
                .filter((AgentPlanVersionView plan) -> ticketId.equals(plan.row().getTicketId()))
                .ifPresent((AgentPlanVersionView plan) -> queueDecision(plan, false));
    }

    @Override
    @Transactional
    public boolean queueApprovedBuild(UUID organizationId, UUID ticketId, UUID planId) {
        // The ticket row is taken first, as the decision's own queue takes it, so the two never both queue.
        if (!agentTicketLock.lock(organizationId, ticketId)) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_SKIPPED,
                    planId, ticketId, AgentRunServiceLogConstant.SKIP_TICKET_DONE);
            return false;
        }
        return agentPlanReader.find(planId)
                .filter((AgentPlanVersionView plan) -> ticketId.equals(plan.row().getTicketId())
                        && plan.reviewState() == PlanReviewState.APPROVED)
                .map((AgentPlanVersionView plan) -> queueDecision(plan, true))
                .orElse(false);
    }

    @Override
    @Transactional
    public AgentPushAllowanceResponse allowPush(User agent, AgentPushAllowanceQueryRequest request) {
        AgentPushAllowanceResponse answer = agentRunQueryService.findPushAllowance(agent, request);
        // A push allowed onto the agent's own open pull request is stamped on that pull request, so the head
        // move the push brings finds an allowance given since the move before it. The other answers stamp
        // nothing: they refuse the push, or no agent pull request is open on the branch yet.
        if (answer.reason() == AgentPushAllowanceReason.OWN_PULL_REQUEST) {
            agentPullRequestRepository.recordPushAllowance(agent.getAgentDetail().getOrganizationId(),
                    request.getRepository(), request.getBranch(), AgentPullRequestState.OPEN, Instant.now(clock));
        }
        return answer;
    }

    @Override
    @Transactional
    public AgentRunResponse startPlan(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID agentUserId) {
        // A run spends its owner's session usage and acts on the repository, so only a person uses this Start.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        // The row is taken before the ticket is read, so its status and runs hold until the run is stored.
        agentRunValidator.ensureTicketOnBoard(agentTicketLock.lock(organizationId, ticketId), boardId, ticketId);
        AgentTicketView ticket = ticketOfBoard(organizationId, boardId, ticketId);
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, List.of(agentUserId));
        UUID ownerUserId = agentRunValidator.ensureAgentStartable(isAssignee(ticket, agentUserId)
                ? agentRoutineService.findFiringOwner(organizationId, agentUserId)
                : Optional.empty(), ticketId, agentUserId);
        agentRunValidator.ensureTicketInTodo(ticketId, ticket.stage());
        // An approved plan is built, not planned again; a person retries the build instead.
        agentRunValidator.ensureNoApprovedPlan(agentPlanReader.hasApproved(ticketId), ticketId);
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, agentUserId);
        agentRunValidator.ensurePlanRunLimitNotReached(ticketId, agentUserId,
                agentRunProperties.getMaxPlanRunsPerTicket(), agentRunProperties.getPlanRunWindow(),
                Instant.now(clock));

        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentUserId)
                .agentOwnerUserId(ownerUserId)
                .kind(AgentRunKind.PLAN)
                .build());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(organizationId, agentUserId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_RUN_STARTED_BY_USER,
                run.getId(), ticketId, agentUserId, user.getId());
        return agentRunMapper.toResponse(run);
    }

    @Override
    @Transactional
    public AgentRun startTicketByDutyRun(User agent, UUID dutyRunId, UUID ticketId) {
        // Record which duty run asks to start which ticket, to explain a call that waits for a lock.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.TICKET_BY_DUTY_RUN_STARTING,
                dutyRunId, ticketId, agent.getId());
        // Only the agent's own running duty run may start a ticket. The duty and the run stay as they are until the
        // start is stored. The duty is locked before the ticket, as everywhere, so two calls never wait for each other.
        AgentRun dutyRun = agentRunQueryService.lockRunningDutyRun(agent, dutyRunId);
        // Read the duty as it is under the lock, with the maximum and the name it has now.
        Duty duty = agentRunValidator.ensureDutyOfRun(
                dutyQueryService.findDuty(dutyRun.getOrganizationId(), dutyRun.getDutyId()), dutyRun);
        // Count only after the lock: another start for this duty may have just used the last place of the week, and a
        // count before the lock would miss it.
        long ticketsStartedThisWeek = agentRunRepository.countStartedByDutySince(dutyRun.getOrganizationId(),
                duty.getId(), Instant.now(clock).minus(AgentRunConstant.DUTY_TICKET_START_WINDOW));
        // Refuse a duty that already started as many tickets as a person allowed it to.
        agentRunValidator.ensureDutyHasTicketStartsLeft(duty, dutyRunId, ticketsStartedThisWeek);
        // Hold the ticket, so everything checked about it below is still true when the start is stored.
        agentRunValidator.ensureTicketToStartFound(agentTicketLock.lock(dutyRun.getOrganizationId(), ticketId),
                dutyRunId, ticketId);
        // The agent must have made the ticket itself: a duty never takes over the work of a person or another agent.
        AgentTicketOrigin ticketOrigin = agentRunValidator.ensureTicketMadeByAgentOfRun(
                agentTicketReader.findOrigin(dutyRun.getOrganizationId(), ticketId), dutyRun, ticketId);
        // A duty starts a ticket once. This goes before the check for a new ticket, because a started ticket has an
        // assignee, and a second request must hear that the ticket had a run and not that it is not new.
        agentRunValidator.ensureTicketNeverHadRun(
                agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId), dutyRunId, ticketId);
        // Only a ticket made during this run that nobody was ever assigned to may be started.
        agentRunValidator.ensureNewTicketOfDutyRun(ticketOrigin, dutyRun, ticketId);
        // A ticket outside TODO is not ready for work, is already worked on or is done.
        agentRunValidator.ensureTicketToStartInTodo(
                agentTicketReader.findLive(dutyRun.getOrganizationId(), ticketId), dutyRunId, ticketId);
        // The run spends the session usage of the agent's owner, so the agent must have one it can be fired for.
        UUID ownerUserId = agentRunValidator.ensureAgentStartable(
                agentRoutineService.findFiringOwner(dutyRun.getOrganizationId(), dutyRun.getAgentUserId()), ticketId,
                dutyRun.getAgentUserId());
        // A ticket gets only a few plan runs a day, which bounds the sessions it spends.
        agentRunValidator.ensurePlanRunLimitNotReached(ticketId, dutyRun.getAgentUserId(),
                agentRunProperties.getMaxPlanRunsPerTicket(), agentRunProperties.getPlanRunWindow(),
                Instant.now(clock));
        // Put the agent on its ticket. The ticket app checks the agent's access and its role on the ticket's board.
        agentTicketAssigner.assignForDutyStart(dutyRun.getOrganizationId(), ticketId, dutyRun.getAgentUserId());
        // Store the plan run with the duty that started it, which the weekly count and the check of the plan's
        // repository read later.
        AgentRun planRun = storeQueued(AgentRun.builder()
                .organizationId(dutyRun.getOrganizationId())
                .ticketId(ticketId)
                .agentUserId(dutyRun.getAgentUserId())
                .agentOwnerUserId(ownerUserId)
                .kind(AgentRunKind.PLAN)
                .startedByDutyId(duty.getId())
                .build());
        // The agent is fired only after the commit, so its session never looks for a run that is not stored.
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(dutyRun.getOrganizationId(),
                dutyRun.getAgentUserId()));
        // Tell the people on the ticket which duty started the work, because no person did.
        agentRunTicketReporter.comment(dutyRun.getOrganizationId(), dutyRun.getAgentUserId(), ticketId,
                buildCommentOfTheStartingDuty(duty));
        // Record the queued run as a business event, by ids only, because a person typed the duty's name.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_RUN_QUEUED_BY_DUTY,
                planRun.getId(), ticketId, dutyRun.getAgentUserId(), duty.getId(), dutyRunId);
        // Record that the call is done, with the run it queued.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.TICKET_BY_DUTY_RUN_STARTED,
                dutyRunId, ticketId, planRun.getId());
        return planRun;
    }

    // The ticket comment that names the duty. A person typed the name, so it is shown as code, where a mention, link
    // or ticket key in it stays plain text.
    private String buildCommentOfTheStartingDuty(Duty duty) {
        // Record for which duty the comment is built, by its id only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunServiceLogConstant.COMMENT_OF_STARTING_DUTY_BUILDING, duty.getId());
        // A backtick or a line break would end the code early, and the rest of the name would be read as markup.
        String nameShownAsCode = duty.getName()
                .replace('`', '\'')
                .replace('\r', ' ')
                .replace('\n', ' ')
                .replace('\t', ' ');
        // The name fills the placeholder and is never part of the format, so a percent sign in it is harmless.
        String comment = String.format(AgentRunConstant.COMMENT_STARTED_BY_DUTY, nameShownAsCode);
        // Record that the comment is ready.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunServiceLogConstant.COMMENT_OF_STARTING_DUTY_BUILT, duty.getId());
        return comment;
    }

    @Override
    @Transactional
    public AgentRunResponse cancelByUser(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID runId) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        ticketOfBoard(organizationId, boardId, ticketId);
        AgentRun run = agentRunValidator.ensureRunFound(
                agentRunRepository.findByIdAndOrganizationId(runId, organizationId)
                        .filter((AgentRun candidate) -> ticketId.equals(candidate.getTicketId())),
                runId, organizationId);
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, List.of(run.getAgentUserId()));

        lockTicketBeforeItsRuns(organizationId, ticketId);
        endForCall(run, AgentRunState.CANCELLED, AgentRunConstant.REASON_CANCELLED_BY_USER, null,
                AgentRunConstant.OPEN_STATES);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_CANCELLED_BY_USER,
                runId, ticketId, user.getId());
        return responseOf(run);
    }

    @Override
    @Transactional
    public void cancelOpenRunsOf(UUID organizationId, UUID ticketId, Collection<UUID> agentUserIds, String reason) {
        lockTicketBeforeItsRuns(organizationId, ticketId);
        for (AgentRun run : agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)) {
            if (agentUserIds.contains(run.getAgentUserId())) {
                cancel(run, reason);
            }
        }
    }

    @Override
    @Transactional
    public void cancelOpenRuns(UUID organizationId, UUID ticketId, String reason) {
        lockTicketBeforeItsRuns(organizationId, ticketId);
        for (AgentRun run : agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)) {
            cancel(run, reason);
        }
    }

    @Override
    @Transactional
    public void cancelOpenRunsOfDuty(UUID organizationId, UUID dutyId, String reason) {
        // Record which duty loses its open run and why, to explain a run that ended without its session.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.OPEN_RUNS_OF_DUTY_CANCELLING,
                organizationId, dutyId, reason);
        // Hold the duty before its run, the order a start and a finish keep, so none of them waits for the other
        // in a circle.
        dutyQueryService.lockDuty(organizationId, dutyId);
        // Read the open runs only under that lock, so a start or a finish that came first is seen.
        List<AgentRun> openRuns = agentRunRepository.findAllByOrganizationIdAndDutyIdAndStateIn(organizationId, dutyId,
                AgentRunConstant.OPEN_STATES);
        // End every open run of the duty; the database allows one at most, and a run that ended keeps its end.
        for (AgentRun openRun : openRuns) {
            cancel(openRun, reason);
        }
        // Record how many open runs the duty had, to explain a stop that cancelled nothing.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.OPEN_RUNS_OF_DUTY_CANCELLED,
                organizationId, dutyId, openRuns.size());
    }

    /**
     * Takes the ticket row before any of its runs, the order a start keeps, for a person's cancel and a change
     * of the ticket that cancels its runs. A call that ends one run on its own keeps the same order through
     * {@link AgentRunTicketOrDutyLock}. A ticket change writes its row only when
     * it flushes, so without this lock it would cancel the run first and then wait for the ticket row, while
     * a start holding that row waits for the run: a deadlock.
     * A ticket deleted in the same transaction is not returned, but its row is already locked by that
     * change; a run whose ticket is gone has no row to lock.
     */
    private void lockTicketBeforeItsRuns(UUID organizationId, UUID ticketId) {
        agentTicketLock.lock(organizationId, ticketId);
    }

    /**
     * The ticket's newest run, the one a retry starts again.
     *
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOTHING_TO_RETRY
     *         when the ticket never had a run
     */
    private AgentRun newestRunToRetry(UUID ticketId) {
        return agentRunValidator.ensureRunToRetry(agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId),
                ticketId);
    }

    /**
     * Writes the start on the agent's user audit trail, in the start's transaction, with the session that
     * started it, so a start made with a leaked machine token can be traced to its session.
     */
    private void recordStart(User agent, AgentRun run) {
        Map<String, Object> details = new HashMap<>();
        details.put(AgentRunConstant.FIELD_RUN_ID, run.getId().toString());
        details.put(AgentRunConstant.FIELD_KIND, run.getKind().name());
        details.put(AgentRunConstant.FIELD_SESSION_ID, run.getSessionId());
        details.put(AgentRunConstant.FIELD_SESSION_URL, run.getSessionUrl());
        userAuditRecorder.record(UserAuditEntry.builder()
                .organizationId(run.getOrganizationId())
                .user(agent)
                .actorKind(UserAuditActorKind.USER)
                .actorId(agent.getId())
                .action(UserAuditAction.AGENT_RUN_STARTED)
                .details(details)
                .build());
    }

    /**
     * Finds a run of the calling agent in the agent's own organization, so a person, who has no agent
     * organization, and an agent of another organization never find it.
     */
    private AgentRun runOfAgent(User agent, UUID runId) {
        UUID organizationId = agent.getAgentDetail() == null ? null : agent.getAgentDetail().getOrganizationId();
        Optional<AgentRun> found = organizationId == null ? Optional.empty()
                : agentRunRepository.findByIdAndOrganizationId(runId, organizationId);
        AgentRun run = found.orElseThrow(() -> agentRunValidator.runNotFound(runId, organizationId));
        agentRunValidator.ensureRunOfCaller(run, agent.getId());
        return run;
    }

    /**
     * Finds a live ticket of the board in the organization, so a request never acts on a ticket of another
     * board or organization through its id.
     */
    private AgentTicketView ticketOfBoard(UUID organizationId, UUID boardId, UUID ticketId) {
        return agentRunValidator.ensureTicketOnBoard(
                agentTicketReader.findLiveOnBoard(organizationId, boardId, ticketId), boardId, ticketId);
    }

    /**
     * Reads the repository and number of the pull request a BUILD run reports, and refuses one outside the
     * repository of the approved plan, so a build never links work in a repository nobody approved.
     */
    private PullRequestCoordinates pullRequestOf(AgentRun run, String pullRequestUrl) {
        Matcher matcher = AgentRunConstant.PULL_REQUEST_URL.matcher(pullRequestUrl);
        agentRunValidator.ensurePullRequestUrlValid(matcher.matches(), run, pullRequestUrl);
        String repository = matcher.group(1) + AgentRunConstant.REPOSITORY_SEPARATOR + matcher.group(2);
        AgentPlanVersion plan = agentRunValidator.ensurePlanOfRun(Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanVersionRepository::findById), run);
        agentRunValidator.ensurePullRequestRepository(run, repository, plan.getRepositoryFullName());
        return new PullRequestCoordinates(repository, Integer.parseInt(matcher.group(3)), plan);
    }

    /**
     * Reads the pull request a BUILD run reports from GitHub, so the link stores only what GitHub answered:
     * the repository as the GitHub installation spells it, the head branch and commit and the author. The
     * installation lists only the repositories of the GitHub organization it is installed on, so a
     * repository it does not list is refused. A pull request GitHub does not know, one that is closed or
     * merged, a head branch in a fork or other than the run's and a failed GitHub call refuse the finish as
     * well, so a row is never stored from the URL alone, and the run stays RUNNING for the session to finish
     * again.
     *
     * GitHub is read before any row is locked or written, so no row lock is held while GitHub answers;
     * {@link #linkPullRequest} stores the link once the ticket row is locked.
     */
    private PullRequestOnGithub readPullRequest(AgentRun run, PullRequestCoordinates coordinates) {
        GithubRepositoryPayload installed = findInstalledRepository(run, coordinates.repository());
        String repository = installed.fullName();
        GithubPullRequestPayload pullRequest = agentRunValidator.ensurePullRequestFound(
                githubClient.getPullRequest(repository, coordinates.number()), run, repository, coordinates.number());
        agentRunValidator.ensurePullRequestNotFromFork(run, pullRequest.headRepository(), repository);
        agentRunValidator.ensurePullRequestOpen(run, pullRequest.state(), repository, coordinates.number());
        return new PullRequestOnGithub(repository, installed.githubRepositoryId(), coordinates, pullRequest);
    }

    /**
     * The repository of the organization's GitHub App installation that the name names, as the installation
     * spells it. GitHub names are case-insensitive, so the name matches in any case. The installation lists
     * only the repositories an organization Owner gave it on GitHub, which an agent cannot change.
     *
     * @param run        the plan or build run, named in a refusal
     * @param repository the repository as "owner/name"
     * @return the installation's repository: its "owner/name" and GitHub's ID of it
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_GITHUB_NOT_CONFIGURED when
     *         the organization has no GitHub connection, or AGW_GITHUB_REPOSITORY_NOT_FOUND when the installation
     *         does not list the repository
     */
    private GithubRepositoryPayload findInstalledRepository(AgentRun run, String repository) {
        agentRunValidator.ensureGithubConfigured(githubClient.isEnabledFor(run.getOrganizationId()), run);
        GithubRepositoryPayload installed = selectRepositoryNamed(githubClient.listRepositories(), repository);
        return agentRunValidator.ensureRepositoryInstalled(Optional.ofNullable(installed), run, repository);
    }

    /**
     * The first of the installation's repositories whose "owner/name" is the given name in any case; null when
     * the installation lists none of that name.
     */
    private GithubRepositoryPayload selectRepositoryNamed(List<GithubRepositoryPayload> installedRepositories,
                                                          String repository) {
        // Look at the installation's repositories in GitHub's order.
        for (GithubRepositoryPayload installed : installedRepositories) {
            // GitHub names are case-insensitive, so the first repository of that name in any case is the one meant.
            if (installed.fullName().equalsIgnoreCase(repository)) {
                return installed;
            }
        }
        return null;
    }

    /**
     * Links the pull request GitHub answered to the run's ticket. The caller holds the ticket row, so the
     * link and the run's end never wait on a ticket change that waits on them.
     *
     * Once the link is stored it publishes an {@link AgentPullRequestLinkedEvent}, so the ticket app shares
     * the pull request for review in the agent's name. The share is made only after the finish commits, so a
     * finish that rolls back shares nothing and a share that fails leaves the link and the run's end in place.
     */
    private void linkPullRequest(AgentRun run, PullRequestOnGithub found) {
        UUID organizationId = run.getOrganizationId();
        String repository = found.repository();
        PullRequestCoordinates coordinates = found.coordinates();
        GithubPullRequestPayload pullRequest = found.pullRequest();
        // Deleting the ticket cancels its open runs in the same transaction, so a ticket gone now means the
        // run ended meanwhile.
        AgentTicketView ticket = agentRunValidator.ensureTicketOfRunningRun(findTicket(run), run);
        agentRunValidator.ensurePullRequestBranch(run, pullRequest.headRef(),
                AgentRunQueryServiceImpl.branchOf(ticket));

        AgentPullRequest linked = AgentPullRequest.builder()
                .organizationId(organizationId)
                .ticketId(ticket.id())
                .planId(coordinates.plan().getId())
                .agentRunId(run.getId())
                .repositoryFullName(repository)
                .number(coordinates.number())
                .url(pullRequest.url())
                .headBranch(pullRequest.headRef())
                .headSha(pullRequest.headSha())
                // The head the run finished on went through no push check: Skills has not read its files. It starts
                // on record as not checked, so the agent's first push after the finish waits until a sweep has read
                // that head on GitHub, and a change it brought in cannot be pushed away again unseen.
                .notCheckedHeadSha(pullRequest.headSha())
                .authorLogin(pullRequest.authorLogin())
                // Only an open pull request is linked, a draft included.
                .state(AgentPullRequestState.OPEN)
                .build();
        try {
            agentPullRequestRepository.saveAndFlush(linked);
        } catch (DataIntegrityViolationException exception) {
            agentRunValidator.ensurePullRequestNotLinked(exception, run, repository, coordinates.number());
            throw exception;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PULL_REQUEST_LINKED,
                run.getId(), ticket.id(), repository, coordinates.number());
        // Ask the ticket app to share the pull request for review in the agent's name once the finish commits.
        applicationEventPublisher.publishEvent(new AgentPullRequestLinkedEvent(organizationId,
                run.getAgentUserId(), ticket.id(), repository, found.githubRepositoryId(), coordinates.number(),
                List.of(coordinates.plan().getFileScope())));
        // The agent's daily update card shows that the build opened its pull request.
        agentRunTicketReporter.reportPhase(organizationId, ticket.id(), run.getAgentUserId(),
                AgentWorkPhase.PR_OPEN);
    }

    /**
     * Ends a run for a call that answers with it. A run that held one of its agent's slots, RUNNING or
     * fired and waiting for its session, frees that slot, so the agent's next queued run is fired after the
     * commit.
     *
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_RUNNING
     *         when the run was in none of the states, also when another call ended it first
     */
    private void endForCall(AgentRun run, AgentRunState state, String reason, String detail,
                            Collection<AgentRunState> fromStates) {
        int ended = agentRunRepository.endAndClear(run.getId(), state, reason, detail, fromStates, Instant.now(clock));
        agentRunValidator.ensureEnded(ended, run);
        if (run.getState() == AgentRunState.RUNNING || run.getFiredAt() != null) {
            applicationEventPublisher.publishEvent(
                    new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
        }
    }

    /**
     * The ACTIVE repository of the organization's Skills repository list that a plan's "owner/name" names on
     * GitHub. An agent works only where the organization's people already record sessions, and an ARCHIVED
     * repository is closed to agents as it is to recording. The name is matched in the list's normalised
     * form, so GitHub's case-insensitive names and a ".git" suffix name the same repository.
     *
     * @param organizationId the organization of the run
     * @param repository     the repository the plan names, as "owner/name"
     * @return the repository, or empty when the list has no ACTIVE repository of that name
     */
    private Optional<RepositoryResponse> findListedRepository(UUID organizationId, String repository) {
        String normalizedRemoteUrl = RemoteUrlHelper.normalize(GithubConstant.WEB_BASE_URL + repository.strip());
        if (normalizedRemoteUrl == null) {
            return Optional.empty();
        }
        return repositoryQueryService.getRepositories(organizationId).stream()
                .filter((RepositoryResponse candidate) -> candidate.status() == RepositoryStatus.ACTIVE
                        && candidate.remoteUrl().equals(normalizedRemoteUrl))
                .findFirst();
    }

    /**
     * The run as stored now; the end cleared the loaded one.
     */
    private AgentRunResponse responseOf(AgentRun run) {
        AgentRun stored = agentRunValidator.ensureRunFound(agentRunRepository.findById(run.getId()), run.getId(),
                run.getOrganizationId());
        return agentRunMapper.toResponse(stored);
    }

    /**
     * The run as stored now, for the session that ended it. Any session of the agent may end any of its running
     * runs with the shared machine token, so the answer leaves out the session link, which names the session
     * the run's fire started.
     */
    private AgentRunResponse buildResponseWithoutSessionLink(AgentRun run) {
        AgentRun stored = agentRunValidator.ensureRunFound(agentRunRepository.findById(run.getId()), run.getId(),
                run.getOrganizationId());
        return agentRunMapper.toNextResponse(stored);
    }

    /**
     * Stores a new QUEUED run at once, so a run another transaction queued on the same ticket meanwhile is
     * refused here by the one-open-run index, as the same 409 as the check before it, and not at the commit.
     */
    private AgentRun storeQueued(AgentRun run) {
        try {
            return agentRunRepository.saveAndFlush(run);
        } catch (DataIntegrityViolationException exception) {
            agentRunValidator.ensureNoParallelRun(exception, run.getTicketId(), run.getAgentUserId());
            throw exception;
        }
    }

    /**
     * Ends a claimed run as FAILED and reports it on its ticket, or for a duty run asks for the notice to the
     * person named for the duty. A run that ended meanwhile, by a cancel, keeps that end and is not reported.
     */
    private void failClaimedRun(UUID runId, String reason, String commentFormat) {
        AgentRun run = agentRunRepository.findById(runId)
                .orElseThrow(() -> agentRunValidator.runNotFound(runId, null));
        agentRunTicketOrDutyLock.lockBeforeTheRun(run);
        if (end(run, AgentRunState.FAILED, reason) == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_ENDED_BEFORE_FIRE_RECORDED,
                    runId, reason);
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FAILED,
                runId, run.getTicketId(), run.getAgentUserId(), reason);
        reportFailure(run, String.format(commentFormat, run.getKind()));
        agentDutyRunNoticeRequester.requestNoticeOfDutyRun(run, AgentDutyRunFailure.NEVER_STARTED);
    }

    /**
     * Moves the ticket of a failed run back to TODO and comments the failure in the agent's name, because a
     * comment needs a user as its author and the run is the agent's. A deleted ticket gets neither.
     */
    private void reportFailure(AgentRun run, String comment) {
        Optional<AgentTicketView> ticket = findTicket(run);
        if (ticket.isEmpty()) {
            return;
        }
        agentRunTicketReporter.reportEnd(run.getOrganizationId(), run.getAgentUserId(), run.getTicketId(), comment);
    }

    /**
     * Cancels an open run. A run that held one of its agent's slots, RUNNING or fired and waiting for its
     * session, frees that slot, so the agent's next queued run is fired after the commit.
     */
    private void cancel(AgentRun run, String reason) {
        if (end(run, AgentRunState.CANCELLED, reason) == 0) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_CANCELLED,
                run.getId(), run.getTicketId(), run.getAgentUserId(), reason);
        if (run.getState() == AgentRunState.RUNNING || run.getFiredAt() != null) {
            applicationEventPublisher.publishEvent(
                    new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
        }
    }

    /**
     * @return 1 when the run was open and ended now, 0 when it had ended before
     */
    private int end(AgentRun run, AgentRunState state, String reason) {
        return agentRunRepository.end(run.getId(), state, reason, null, AgentRunConstant.OPEN_STATES,
                Instant.now(clock));
    }

    /**
     * Stores the version's run row at once, so a version another run stored meanwhile under the same number
     * is refused here as a conflict and not at the commit.
     */
    private AgentPlanVersion storePlanVersion(AgentRun run, AgentPlanVersion version) {
        try {
            return agentPlanVersionRepository.saveAndFlush(version);
        } catch (DataIntegrityViolationException exception) {
            agentRunValidator.ensureNoParallelPlan(exception, run);
            throw exception;
        }
    }

    // The duty a duty run works for, or null for a ticket run and for a duty that is gone. A fire claim reads it
    // without a lock, so a duty stopped or changed just after that read may still fire the run once. A stop cancels
    // the open run itself, so the start of that session is refused; after a pause or a change of agent the start
    // locks the duty first and cancels the run.
    private Duty findDutyOfDutyRun(AgentRun run) {
        // A ticket run works for no duty, so none is looked up.
        if (run.getKind() != AgentRunKind.DUTY) {
            return null;
        }
        return dutyQueryService.findDuty(run.getOrganizationId(), run.getDutyId()).orElse(null);
    }

    // Holds the duty of a duty run until the start is saved. The start waited for this lock and the fire lock, so the
    // run must still be QUEUED: cancelling it for its duty would otherwise end a run that another start made RUNNING.
    private void lockDutyOfDutyRun(AgentRun run) {
        // A ticket run works for no duty, so there is nothing to lock.
        if (run.getKind() != AgentRunKind.DUTY) {
            return;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DUTY_OF_RUN_LOCKING,
                run.getId(), run.getDutyId());
        agentRunTicketOrDutyLock.lockBeforeTheRun(run);
        agentRunValidator.ensureStillQueued(run, agentRunRepository.findStateById(run.getId()));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DUTY_OF_RUN_LOCKED,
                run.getId(), run.getDutyId());
    }

    // The live ticket of a ticket run, held until the start is saved, or null for a duty run and for a ticket that
    // is gone.
    private AgentTicketView lockAndFindTicketOfTicketRun(AgentRun run) {
        // A duty run works on no ticket, so none is locked or read.
        if (run.getKind() == AgentRunKind.DUTY) {
            return null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.TICKET_OF_RUN_LOCKING,
                run.getId(), run.getTicketId());
        AgentTicketView ticket = null;
        // A ticket whose row is gone cannot be read.
        if (agentTicketLock.lock(run.getOrganizationId(), run.getTicketId())) {
            ticket = agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId()).orElse(null);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.TICKET_OF_RUN_LOCKED,
                run.getId(), run.getTicketId(), ticket != null);
        return ticket;
    }

    // Whether the ticket of a ticket run is gone, done or no longer assigned to the run's agent. A duty run has no
    // ticket, which must not read as a closed one.
    private boolean isTicketOfTicketRunClosed(AgentRun run, AgentTicketView ticket) {
        // A duty run does not depend on a ticket.
        if (run.getKind() == AgentRunKind.DUTY) {
            return false;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.TICKET_OF_RUN_CHECKING,
                run.getId(), run.getTicketId());
        boolean closed = ticket == null || ticket.stage() == AgentTicketStage.DONE
                || !agentTicketReader.isAgentAssigned(ticket.organizationId(), ticket.id(), run.getAgentUserId());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.TICKET_OF_RUN_CHECKED,
                run.getId(), run.getTicketId(), closed);
        return closed;
    }

    // The name of the workflow the run's session follows: the one its duty names, or the one of the run's kind.
    private String selectWorkflowName(AgentRun run, Duty duty) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.WORKFLOW_OF_RUN_SELECTING,
                run.getId(), run.getKind());
        String workflowName;
        // Each duty names its own workflow; every other run follows the workflow of its kind.
        if (duty != null) {
            workflowName = duty.getWorkflowName();
        } else {
            workflowName = AgentWorkflowConstant.WORKFLOW_OF_KIND.get(run.getKind());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.WORKFLOW_OF_RUN_SELECTED,
                run.getId(), workflowName);
        return workflowName;
    }

    // The live ticket a ticket run works on, or null for a duty run and for a ticket that is gone.
    private AgentTicketView findTicketOfTicketRun(AgentRun run) {
        // A duty run works on no ticket, so none is looked up.
        if (run.getKind() == AgentRunKind.DUTY) {
            return null;
        }
        return agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId()).orElse(null);
    }

    // Whether a duty run has lost its duty's wish to run. A duty wants the run only while it is ACTIVE and still
    // names the run's agent.
    private boolean isDutyRunNoLongerWanted(AgentRun run, Duty duty) {
        // A ticket run does not depend on a duty.
        if (run.getKind() != AgentRunKind.DUTY) {
            return false;
        }
        // Nobody wants the run of a duty that is gone.
        if (duty == null) {
            return true;
        }
        return duty.getStatus() != DutyStatus.ACTIVE || !duty.getAgentUserId().equals(run.getAgentUserId());
    }

    // Why the run of a duty that no longer wants it is cancelled. A person's stop is told apart from every other
    // change: a pause, another agent or a duty that is gone.
    private String selectDutyCancelReason(Duty duty) {
        // Only a duty that still exists can say that a person stopped it.
        if (duty != null && duty.getStatus() == DutyStatus.STOPPED) {
            return AgentRunConstant.REASON_DUTY_STOPPED;
        }
        return AgentRunConstant.REASON_DUTY_CHANGED;
    }

    // Whether a ticket run has lost its ticket. A duty run has no ticket, which must not read as a deleted one.
    private boolean isTicketOfTicketRunGone(AgentRun run, AgentTicketView ticket) {
        return run.getKind() != AgentRunKind.DUTY && ticket == null;
    }

    // The text the fired session starts from. A duty run names no ticket in it.
    private String buildFireText(AgentRun run, AgentTicketView ticket) {
        String ticketKey = null;
        // A ticket run tells its session which ticket it works on.
        if (ticket != null) {
            ticketKey = ticket.key();
        }
        return JsonUtil.toJson(new AgentRunFireText(AgentRunConstant.FIRE_TEXT_VERSION, run.getId(), run.getKind(),
                ticketKey));
    }

    /**
     * Whether the current signed release of the run's repository delivers the run's workflow: the workflow of
     * its kind, the file its brief names, or for a duty run the workflow its duty names. The session follows
     * that file as the release delivers it, which the delivery
     * restores when the branch changed it, so a run whose release lacks it cannot start: it ends as FAILED,
     * its ticket goes back to TODO with a comment that names the path, and a run that was fired frees its
     * agent's slot for the next run. A duty run has no ticket, so its end asks for the notice
     * to the person named for the duty.
     *
     * @param run  the run
     * @param duty the duty of a duty run, null for a ticket run
     * @return true when the release delivers it; false when not, whether the run failed now or had ended before
     */
    private boolean workflowReleasedOrFail(AgentRun run, Duty duty) {
        String workflowPath;
        boolean released;
        if (duty == null) {
            workflowPath = AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind());
            released = isReleased(run, workflowPath);
        } else {
            // Each duty names its own workflow, and only a release of the duty's own repository counts.
            workflowPath = String.format(AgentWorkflowConstant.DUTY_WORKFLOW_PATH_FORMAT, duty.getWorkflowName());
            released = isReleasedForDuty(run, duty, workflowPath);
        }
        if (released) {
            return true;
        }
        agentRunTicketOrDutyLock.lockBeforeTheRun(run);
        if (end(run, AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED) == 0) {
            return false;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.RUN_WORKFLOW_NOT_PUBLISHED,
                run.getId(), run.getTicketId(), run.getAgentUserId(), workflowPath);
        reportFailure(run, String.format(AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, run.getKind(),
                workflowPath));
        agentDutyRunNoticeRequester.requestNoticeOfDutyRun(run, AgentDutyRunFailure.NEVER_STARTED);
        if (run.getFiredAt() != null) {
            applicationEventPublisher.publishEvent(
                    new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
        }
        return false;
    }

    /**
     * Whether the newest release of the run's repository holds the path. A build or fix run works in the
     * repository its plan names. A plan run chooses its repository only when it submits the plan, so any
     * active repository whose release delivers the path will do; requiring all of them would block every plan
     * run while one repository, such as one a session just added, has no release yet.
     */
    private boolean isReleased(AgentRun run, String path) {
        UUID organizationId = run.getOrganizationId();
        List<UUID> repositoryIds = run.getPlanId() == null
                ? releaseQueryService.getActiveRepositoryIds(organizationId)
                : agentPlanVersionRepository.findById(run.getPlanId())
                        .flatMap((AgentPlanVersion plan) -> findListedRepository(organizationId,
                                plan.getRepositoryFullName()))
                        .map((RepositoryResponse repository) -> List.of(repository.id()))
                        .orElse(List.of());
        for (UUID repositoryId : repositoryIds) {
            boolean delivered = releaseQueryService.findLatest(organizationId, repositoryId)
                    .filter((Release release) -> release.getManifest().stream()
                            .map(ReleaseEntry::path)
                            .anyMatch(path::equals))
                    .isPresent();
            if (delivered) {
                return true;
            }
        }
        return false;
    }

    // Whether the newest release of the duty's own repository holds the path. The repository must be ACTIVE and on
    // github.com under a name GitHub allows, because the session works in it by that name. A release of another
    // repository never counts. The log names what is missing, and never the remote, which may hold any text.
    private boolean isReleasedForDuty(AgentRun run, Duty duty, String path) {
        // Find the duty's repository among those of the organization.
        RepositoryResponse dutyRepository = null;
        for (RepositoryResponse repository : repositoryQueryService.getRepositories(run.getOrganizationId())) {
            if (repository.id().equals(duty.getRepositoryId())) {
                dutyRepository = repository;
            }
        }
        // Name the first thing that keeps the session from working there with the workflow.
        String cause;
        if (dutyRepository == null || dutyRepository.status() != RepositoryStatus.ACTIVE) {
            cause = AgentWorkflowServiceLogConstant.CAUSE_REPOSITORY_NOT_ACTIVE;
        } else if (RemoteUrlHelper.findGithubFullName(dutyRepository.remoteUrl()).isEmpty()) {
            cause = AgentWorkflowServiceLogConstant.CAUSE_REPOSITORY_NOT_ON_GITHUB;
        } else {
            Release latest = releaseQueryService.findLatest(run.getOrganizationId(), dutyRepository.id()).orElse(null);
            if (latest == null) {
                cause = AgentWorkflowServiceLogConstant.CAUSE_NO_RELEASE;
            } else {
                for (ReleaseEntry entry : latest.getManifest()) {
                    if (entry.path().equals(path)) {
                        return true;
                    }
                }
                cause = AgentWorkflowServiceLogConstant.CAUSE_WORKFLOW_NOT_IN_RELEASE;
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.DUTY_WORKFLOW_NOT_USABLE,
                run.getId(), duty.getId(), duty.getRepositoryId(), path, cause);
        return false;
    }

    /**
     * The ticket text a run's brief serves. A plan run serves the ticket as it reads now. A build or fix run
     * serves the text the approved plan's own run served, the text the approver read the plan against, so an
     * edit of the ticket after the approval never steers the build. A duty run has no ticket, so it serves none.
     */
    private ServedText servedTextOf(AgentRun run, AgentTicketView ticket) {
        if (run.getKind() == AgentRunKind.DUTY) {
            return new ServedText(null, null, null);
        }
        if (run.getKind() == AgentRunKind.PLAN) {
            return new ServedText(ticket.title(), ticket.description(),
                    AgentRunTicketText.sha256(ticket.title(), ticket.description()));
        }
        AgentRun planRun = Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanVersionRepository::findById)
                .map(AgentPlanVersion::getRunId)
                .flatMap(agentRunRepository::findById)
                .filter((AgentRun candidate) -> candidate.getServedSha256() != null)
                .orElseThrow(() -> agentRunValidator.planTextMissing(run));
        return new ServedText(planRun.getServedTitle(), planRun.getServedDescription(), planRun.getServedSha256());
    }

    private Optional<AgentTicketView> findTicket(AgentRun run) {
        return agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId());
    }

    /**
     * Whether the run's ticket is live and worked without a pull request: a drill, or an incident worked by a
     * playbook. A ticket that is gone counts as neither, so its build run still needs the pull request it opened.
     */
    private boolean isTicketWithoutPullRequest(AgentRun run) {
        Optional<AgentTicketView> ticket = findTicket(run);
        if (ticket.isEmpty()) {
            return false;
        }
        return ticket.get().withoutPullRequest();
    }

    /**
     * Hands the results of a procedure to a person: the build run worked a drill (a runbook's steps, a playbook
     * or a chaos experiment) or an incident's playbook and reported its results in comments, and no pull request
     * will move the ticket on, so the finish moves it to IN_REVIEW, where the reviewer checks the results and
     * closes the ticket. The move runs under the ticket row the finish holds,
     * and the reviewer's later DONE cancels only open runs, so this SUCCEEDED run stays as it is.
     */
    private void moveProcedureTicketToReview(AgentRun run) {
        agentRunTicketReporter.move(run.getOrganizationId(), run.getTicketId(), run.getAgentUserId(),
                AgentRunConstant.STATUSES_LEFT_ON_DRILL_FINISH, AgentTicketStage.IN_REVIEW);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunServiceLogConstant.DRILL_BUILD_FINISHED_WITHOUT_PULL_REQUEST, run.getId(), run.getTicketId(),
                run.getAgentUserId());
    }

    private boolean isAssignee(AgentTicketView ticket, UUID userId) {
        return agentTicketReader.isAgentAssigned(ticket.organizationId(), ticket.id(), userId);
    }

    private Optional<AgentRunFireClaim> noRunToFire(UUID organizationId, UUID agentUserId, String reason) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.NO_RUN_TO_FIRE,
                organizationId, agentUserId, reason);
        return Optional.empty();
    }

    /**
     * Queues the run a decided version asks for, when it is still the ticket's newest version, the ticket
     * is open and has no open run, and the decision has not queued its run yet. The caller holds the ticket
     * row, so this check and the queue cannot cross a submit, a finish or another decision.
     *
     * @param bySweep whether the sweep asks, which repeats the call every few minutes
     * @return true when a run was queued
     */
    private boolean queueDecision(AgentPlanVersionView plan, boolean bySweep) {
        UUID ticketId = plan.row().getTicketId();
        Optional<AgentTicketView> ticket = agentTicketReader.findLive(plan.row().getOrganizationId(), ticketId)
                .filter((AgentTicketView found) -> found.stage() != AgentTicketStage.DONE);
        if (ticket.isEmpty()) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_TICKET_DONE, bySweep);
            return false;
        }
        boolean latest = agentPlanReader.findLatest(ticketId)
                .filter((AgentPlanVersionView newest) -> newest.row().getId().equals(plan.row().getId()))
                .isPresent();
        if (!latest) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_PLAN_NOT_LATEST, bySweep);
            return false;
        }
        if (agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_RUN_OPEN, bySweep);
            return false;
        }
        if (plan.reviewState() == PlanReviewState.APPROVED) {
            return queueBuild(plan, ticket.get(), bySweep);
        }
        if (plan.reviewState() == PlanReviewState.CHANGES_REQUESTED) {
            return queueReplan(plan, ticket.get(), bySweep);
        }
        skipDecision(plan, AgentRunServiceLogConstant.SKIP_PLAN_NOT_DECIDED, bySweep);
        return false;
    }

    /**
     * Queues the BUILD run of an approved version. When another ticket builds on a file the plan names, the
     * run waits for that ticket and the ticket says why; the wait ends when that build ends.
     *
     * @return true when the run was queued, waiting or not
     */
    private boolean queueBuild(AgentPlanVersionView plan, AgentTicketView ticket, boolean bySweep) {
        // A decision queues its build once; a repeated call, such as the sweep's, queues nothing more.
        if (agentRunRepository.existsByPlanIdAndKind(plan.row().getId(), AgentRunKind.BUILD)) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_ALREADY_QUEUED, bySweep);
            return false;
        }
        Optional<UUID> ownerUserId = fireableOwnerOf(plan, ticket, bySweep);
        // An agent that cannot be started now builds nothing; fireableOwnerOf has recorded why.
        if (ownerUserId.isEmpty()) {
            return false;
        }
        FileScopeOverlapInternal overlap = fileScopeOverlap.findOverlap(plan.row()).orElse(null);
        UUID waitingForTicketId = null;
        // A build that shares files with another ticket's build waits for that ticket; without shared files it
        // waits for nobody.
        if (overlap != null) {
            waitingForTicketId = overlap.ticketId();
        }
        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(plan.row().getOrganizationId())
                .ticketId(plan.row().getTicketId())
                .agentUserId(plan.row().getAgentUserId())
                .agentOwnerUserId(ownerUserId.get())
                .kind(AgentRunKind.BUILD)
                .planId(plan.row().getId())
                .waitingForTicketId(waitingForTicketId)
                .build());
        // A build that shares files with another ticket's build waits for it instead of firing now.
        if (overlap != null) {
            UUID blockingTicketId = overlap.ticketId();
            AgentTicketView blockingTicket = agentTicketReader.findLive(plan.row().getOrganizationId(),
                    blockingTicketId).orElse(null);
            String blockingKey = blockingTicketId.toString();
            // The comment names the other ticket by its key; one deleted meanwhile, or without a key, keeps its id.
            if (blockingTicket != null && blockingTicket.key() != null) {
                blockingKey = blockingTicket.key();
            }
            // The build waits for another ticket: say so on the ticket, with the other ticket and the shared files.
            String buildWaits = String.format(AgentRunConstant.COMMENT_BUILD_WAITS, blockingKey,
                    String.join(AgentRunConstant.LIST_SEPARATOR, overlap.paths()));
            agentRunTicketReporter.comment(plan.row().getOrganizationId(), plan.row().getAgentUserId(),
                    plan.row().getTicketId(), buildWaits);
            // A ticket comment alone reaches nobody, so the agent's owner is told too. The whole organization reads
            // that notice, so it carries only the fact and the link to the ticket's runs, not the files or the
            // other ticket.
            agentRunTicketReporter.notifyOwner(plan.row().getOrganizationId(), plan.row().getAgentUserId(),
                    plan.row().getTicketId(), AgentWorkPhase.BUILD_WAITING,
                    String.format(AgentRunConstant.NOTICE_BUILD_WAITS,
                            agentRunTicketReporter.ticketRunsUrl(ticket.boardId(), plan.row().getTicketId())));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.BUILD_WAITS,
                    run.getId(), plan.row().getTicketId(), blockingTicketId, overlap.paths());
            return true;
        }
        applicationEventPublisher.publishEvent(
                new AgentRunFireRequestedEvent(plan.row().getOrganizationId(), plan.row().getAgentUserId()));
        // The agent's daily update card shows that the approved plan's build waits for its session.
        agentRunTicketReporter.reportPhase(plan.row().getOrganizationId(), plan.row().getTicketId(),
                plan.row().getAgentUserId(), AgentWorkPhase.BUILD_QUEUED);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_QUEUED,
                plan.row().getId(), plan.row().getTicketId(), run.getId(), run.getKind());
        return true;
    }

    /**
     * Queues a new PLAN run after a request for changes, whose brief serves every earlier version with all
     * feedback people gave on it. A ticket with too many rejected versions, or without plan runs left today, goes back to TODO
     * with a comment instead, so a plan that keeps missing stops spending sessions.
     *
     * @return true when the run was queued
     */
    private boolean queueReplan(AgentPlanVersionView plan, AgentTicketView ticket, boolean bySweep) {
        UUID ticketId = plan.row().getTicketId();
        if (plan.decision() == null || agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(ticketId,
                AgentRunKind.PLAN, plan.decision().createdAt())) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_ALREADY_QUEUED, bySweep);
            return false;
        }
        long rejected = agentPlanReader.countRejected(ticketId);
        if (rejected >= AgentRunConstant.MAX_REJECTED_PLAN_VERSIONS) {
            agentRunTicketReporter.reportEnd(plan.row().getOrganizationId(), plan.row().getAgentUserId(), ticketId,
                    String.format(AgentRunConstant.COMMENT_PLAN_REJECTED_TOO_OFTEN, plan.row().getVersionNumber(),
                            rejected, agentRunTicketReporter.ticketRunsUrl(ticket.boardId(), ticketId)));
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_REJECTED_TOO_OFTEN, bySweep);
            return false;
        }
        int maxPlanRuns = agentRunProperties.getMaxPlanRunsPerTicket();
        long planRuns = agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                Instant.now(clock).minus(agentRunProperties.getPlanRunWindow()));
        if (planRuns >= maxPlanRuns) {
            agentRunTicketReporter.reportEnd(plan.row().getOrganizationId(), plan.row().getAgentUserId(), ticketId,
                    String.format(AgentRunConstant.COMMENT_PLAN_RUN_LIMIT_REACHED, plan.row().getVersionNumber(),
                            maxPlanRuns, agentRunTicketReporter.ticketRunsUrl(ticket.boardId(), ticketId)));
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_PLAN_RUN_LIMIT_REACHED, bySweep);
            return false;
        }
        Optional<UUID> ownerUserId = fireableOwnerOf(plan, ticket, bySweep);
        if (ownerUserId.isEmpty()) {
            return false;
        }
        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(plan.row().getOrganizationId())
                .ticketId(ticketId)
                .agentUserId(plan.row().getAgentUserId())
                .agentOwnerUserId(ownerUserId.get())
                .kind(AgentRunKind.PLAN)
                .build());
        applicationEventPublisher.publishEvent(
                new AgentRunFireRequestedEvent(plan.row().getOrganizationId(), plan.row().getAgentUserId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_QUEUED,
                plan.row().getId(), ticketId, run.getId(), run.getKind());
        return true;
    }

    /**
     * The owner whose session the agent of a decided plan runs in. An agent that was unassigned or can no
     * longer be started gets no run, and the ticket says so, so the decision is not lost without a trace.
     * The sweep, which tries again every few minutes until the agent can be started, does not say it again.
     */
    private Optional<UUID> fireableOwnerOf(AgentPlanVersionView plan, AgentTicketView ticket, boolean bySweep) {
        Optional<UUID> ownerUserId = isAssignee(ticket, plan.row().getAgentUserId())
                ? agentRoutineService.findFiringOwner(plan.row().getOrganizationId(), plan.row().getAgentUserId())
                : Optional.empty();
        if (ownerUserId.isEmpty() && bySweep) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_NOT_FIREABLE, true);
        } else if (ownerUserId.isEmpty()) {
            agentRunTicketReporter.comment(plan.row().getOrganizationId(), plan.row().getAgentUserId(), plan.row().getTicketId(),
                    String.format(AgentRunConstant.COMMENT_DECISION_NOT_QUEUED, plan.row().getVersionNumber(),
                            AgentRunConstant.DECISION_WORD_OF_REVIEW_STATE.get(plan.reviewState())));
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_SKIPPED,
                    plan.row().getId(), plan.row().getTicketId(), AgentRunServiceLogConstant.SKIP_NOT_FIREABLE);
        }
        return ownerUserId;
    }

    /**
     * Logs why a decision queued no run. The sweep repeats its call every few minutes for as long as the
     * reason holds, so its skips are logged at debug.
     */
    private void skipDecision(AgentPlanVersionView plan, String reason, boolean bySweep) {
        if (bySweep) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_SKIPPED,
                    plan.row().getId(), plan.row().getTicketId(), reason);
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.DECISION_SKIPPED,
                    plan.row().getId(), plan.row().getTicketId(), reason);
        }
    }

    /**
     * A pull request as GitHub answered for a finish, with the repository as the installation spells it and
     * GitHub's ID of it.
     */
    private record PullRequestOnGithub(String repository, long githubRepositoryId,
                                       PullRequestCoordinates coordinates, GithubPullRequestPayload pullRequest) {
    }

    /**
     * The pull request a BUILD run reports, read from its URL, with the approved plan it must belong to.
     */
    private record PullRequestCoordinates(String repository, int number, AgentPlanVersion plan) {
    }

    /**
     * The ticket title and description a brief serves, with their SHA-256.
     */
    private record ServedText(String title, String description, String sha256) {
    }
}
