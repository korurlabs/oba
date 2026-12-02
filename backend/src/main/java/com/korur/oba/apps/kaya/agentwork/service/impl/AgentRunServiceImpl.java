package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentWorkflowServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireText;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunFinishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.listener.AgentRunFireListener;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentPullRequestValidator;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.identity.entity.UserAuditEntry;
import com.korur.oba.apps.kaya.identity.enums.UserAuditAction;
import com.korur.oba.apps.kaya.identity.enums.UserAuditActorKind;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.UserAuditRecorder;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;
import com.korur.oba.apps.kaya.plan.service.PlanService;
import com.korur.oba.apps.kaya.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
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
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.event.AgentRunCreatedEvent;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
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
    private final AgentTicketQueryService agentTicketQueryService;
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
    private final UserQueryService userQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final LoggingService loggingService;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentRunMapper agentRunMapper;
    private final UserAccessHelper userAccessHelper;
    private final AgentValidator agentValidator;
    private final UserAuditRecorder userAuditRecorder;
    private final GithubClient githubClient;

    /**
     * Resolved when a retry releases a held run: the pull request service cancels a ticket's runs through
     * this service, so a constructor reference to it would be a cycle.
     */
    private final ObjectProvider<AgentPullRequestService> agentPullRequestServiceProvider;
    private final FileScopeOverlap fileScopeOverlap;
    private final AgentRunTicketReporter agentRunTicketReporter;
    private final AgentPullRequestValidator agentPullRequestValidator;
    private final EntityManager entityManager;
    private final AgentRunSessionLinker agentRunSessionLinker;
    private final RunAgentReader runAgentReader;

    @Override
    @Transactional
    public Optional<AgentRun> enqueuePlan(UUID organizationId, UUID ticketId, UUID agentUserId, UserKind actorKind) {
        if (actorKind != UserKind.HUMAN) {
            return skipEnqueue(organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_ACTOR_NOT_PERSON);
        }
        Optional<UUID> ownerUserId = agentRoutineService.findFiringOwner(organizationId, agentUserId);
        if (ownerUserId.isEmpty()) {
            // Most assignees are people, and the routine service already logged why an agent cannot start.
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.ENQUEUE_SKIPPED,
                    organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_NOT_FIREABLE);
            return Optional.empty();
        }
        Optional<AgentTicket> ticket = agentTicketQueryService.findLive(ticketId);
        if (ticket.isEmpty() || !organizationId.equals(ticket.get().getOrganizationId())) {
            return skipEnqueue(organizationId, ticketId, agentUserId,
                    AgentRunServiceLogConstant.SKIP_TICKET_OF_OTHER_ORGANIZATION);
        }
        if (ticket.get().getStage() != AgentTicketStage.TODO) {
            return skipEnqueue(organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_TICKET_NOT_TODO);
        }
        // An approved plan is built, not planned again; a person retries the build instead.
        if (agentPlanReader.hasApproved(ticketId)) {
            return skipEnqueue(organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_PLAN_APPROVED);
        }
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, agentUserId);
        ensurePlanRunCapNotReached(ticketId, agentUserId);

        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentUserId)
                .agentOwnerUserId(ownerUserId.get())
                .kind(AgentRunKind.PLAN)
                .build());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(organizationId, agentUserId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_QUEUED,
                organizationId, ticketId, agentUserId, run.getId(), run.getKind());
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
            Optional<AgentTicket> ticket = findTicket(run);
            if (ticket.isEmpty()) {
                cancel(run, AgentRunConstant.REASON_TICKET_DELETED);
                continue;
            }
            if (!workflowReleasedOrFail(run)) {
                continue;
            }
            // A fix run builds on its pull request's head, which may have moved since the run was queued.
            boolean fixRun = run.getKind() == AgentRunKind.FIX || run.getKind() == AgentRunKind.CI_FIX;
            if (fixRun && agentPullRequestServiceProvider.getObject().holdBeforeFire(run)) {
                continue;
            }
            if (agentRunRepository.claimForFire(run.getId(), AgentRunState.QUEUED, now) == 0) {
                continue;
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_CLAIMED_FOR_FIRE,
                    organizationId, agentUserId, run.getId(), run.getKind());
            String fireText = JsonUtil.toJson(new AgentRunFireText(AgentRunConstant.FIRE_TEXT_VERSION, run.getId(),
                    run.getKind(), ticket.get().getKey()));
            return Optional.of(new AgentRunFireClaim(run.getId(), fireText));
        }
        return noRunToFire(organizationId, agentUserId, AgentRunServiceLogConstant.SKIP_NOTHING_QUEUED);
    }

    @Override
    @Transactional
    public void recordFire(UUID runId, RoutineFireResult result) {
        // A refused secret stays refused until an ADMIN rotates it, so the run ends now instead of waiting
        // for a refire that would meet the same answer. That end writes the ticket, so the ticket row is
        // taken before the record takes the run row.
        boolean refused = result.status() == RoutineFireStatus.UNAUTHORIZED;
        if (refused) {
            agentRunRepository.findById(runId)
                    .ifPresent((AgentRun run) -> lockTicketBeforeItsRuns(run.getOrganizationId(), run.getTicketId()));
        }
        agentRunRepository.recordFire(runId, result.status(), result.sessionUrl(), Instant.now(clock));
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
     * Keeps the cancel of a run whose ticket closed: the refusal tells the session to stop, and the run
     * must not stay QUEUED for the next pickup.
     *
     * The locks are taken in one order: the agent's fire lock, which a fire claim also takes, then the
     * ticket row, as a ticket update does before it cancels the ticket's runs, then the run row through
     * the conditional update. So the RUNNING count read under the fire lock holds until the commit, and a
     * start never waits on a ticket update that waits on the start's run.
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

        agentRunRepository.lockFires(AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agent.getId());
        boolean ticketLive = agentTicketLock.lock(organizationId, run.getTicketId());
        Optional<AgentTicket> ticket = ticketLive ? findTicket(run) : Optional.empty();
        if (ticket.isEmpty() || ticket.get().getStage() == AgentTicketStage.DONE
                || !isAssignee(ticket.get(), agent.getId())) {
            cancel(run, AgentRunConstant.REASON_TICKET_CLOSED);
            throw agentRunValidator.ticketClosed(run);
        }
        // Only RUNNING runs count: the run being started is fired and QUEUED, so counting fired runs too
        // would count it against itself.
        agentRunValidator.ensureAgentNotBusy(
                agentRunRepository.countByAgentUserIdAndState(agent.getId(), AgentRunState.RUNNING),
                agentRunProperties.getMaxBusyRunsPerAgent(), run);
        if (!workflowReleasedOrFail(run)) {
            throw agentRunValidator.workflowNotPublished(run, AgentWorkflowConstant.WORKFLOW_OF_KIND.get(run.getKind()));
        }

        ServedText served = servedTextOf(run, ticket.get());
        Instant now = Instant.now(clock);
        int started = agentRunRepository.start(runId, AgentRunState.QUEUED, AgentRunState.RUNNING, now,
                now.plus(agentRunProperties.deadlineOf(run.getKind())), sessionId, sessionUrl, served.title(),
                served.description(), served.sha256(), releaseNumber);
        if (started == 0) {
            // Another start or a cancel came first; the update cleared the loaded run, so read it again.
            throw agentRunValidator.notQueued(agentRunRepository.findById(runId).orElse(run));
        }

        Set<AgentTicketStage> leftStatuses = run.getKind() == AgentRunKind.FIX || run.getKind() == AgentRunKind.CI_FIX
                ? AgentRunConstant.STATUSES_LEFT_ON_FIX_START
                : AgentRunConstant.STATUSES_LEFT_ON_START;
        agentRunTicketReporter.move(organizationId, run.getTicketId(), agent.getId(), leftStatuses,
                AgentTicketStage.IN_PROGRESS);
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
        AgentRun run = runOfAgent(agent, runId);
        agentRunValidator.ensurePlanRun(run);
        agentRunValidator.ensureRunning(run);
        RepositoryResponse repository = agentRunValidator.ensureRepositoryAllowed(run, request.repository(),
                findListedRepository(run.getOrganizationId(), request.repository()));
        // Any live machine token adds a repository to the Kaya list by recording a session in it, the agent's
        // own token included, so the list alone would let an agent widen where it may change code. The
        // repositories of the GitHub App installation are chosen by an organization Owner on GitHub, so a plan
        // must also name one of those, and it keeps the name as the installation spells it, the name its pull
        // requests carry.
        String repositoryFullName = installedRepository(run, repository.remoteUrl()
                .substring(repository.remoteUrl().indexOf(AgentRunConstant.REPOSITORY_SEPARATOR) + 1));
        agentRunValidator.ensureFileScope(run, request.fileScope());
        // A person's cancel, a session's fail or finish and a ticket change end a run only while they hold
        // its ticket row. Under that row the run's stored state holds until this submit commits, so a run
        // ended since the first read stores no version. A ticket gone now cancelled the run with it. The
        // ticket row is taken before the plan row, as every writer of the ticket's agent plan does.
        if (!agentTicketLock.lock(run.getOrganizationId(), run.getTicketId())) {
            throw agentRunValidator.ticketClosed(run);
        }
        agentRunValidator.ensureStillRunning(run, agentRunRepository.findStateById(run.getId())
                .orElseThrow(() -> agentRunValidator.runNotFound(runId, run.getOrganizationId())));
        AgentTicket ticket = agentTicketQueryService.findLive(run.getTicketId())
                .orElseThrow(() -> agentRunValidator.ticketClosed(run));

        // The plan names the repository the build will change, so Kaya lists the plan under it.
        UUID repositoryId = repository.id();
        Optional<AgentPlanVersionView> previous = agentPlanReader.findLatest(run.getTicketId());
        PlanVersion planVersion = planService.submitAgentVersion(run.getOrganizationId(), run.getTicketId(),
                run.getAgentUserId(), repositoryId, ticket.getTitle(), request.content());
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

        agentRunTicketReporter.comment(run.getOrganizationId(), agent.getId(), run.getTicketId(),
                String.format(AgentRunConstant.COMMENT_PLAN_WAITING, version.getVersionNumber(),
                        planQueryService.getPlanPageUrl(version.getPlanId())));
        boolean superseded = previous.filter((AgentPlanVersionView plan) -> plan.reviewState() == PlanReviewState.OPEN)
                .isPresent();
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_SUBMITTED,
                runId, run.getTicketId(), version.getPlanId(), version.getVersionNumber(), superseded);
        return agentRunMapper.toPlanVersionResponse(new AgentPlanVersionView(version, planVersion.getContent(),
                planVersion.getContentSha256(), PlanReviewState.OPEN, null, List.of()));
    }

    @Override
    @Transactional
    public AgentRunResponse finish(User agent, UUID runId, AgentRunFinishRequest request) {
        AgentRun run = runOfAgent(agent, runId);
        agentRunValidator.ensureRunning(run);
        String pullRequestUrl = request == null || request.pullRequestUrl() == null ? null
                : request.pullRequestUrl().trim();
        agentRunValidator.ensurePullRequestReport(run, pullRequestUrl);
        if (run.getKind() == AgentRunKind.PLAN) {
            agentRunValidator.ensurePlanSubmitted(agentPlanVersionRepository.existsByRunId(runId), run);
        }
        // GitHub is read before any row is locked, so no ticket change waits while GitHub answers.
        PullRequestOnGithub pullRequest = run.getKind() == AgentRunKind.BUILD
                ? readPullRequest(run, pullRequestOf(run, pullRequestUrl))
                : null;

        lockTicketBeforeItsRuns(run.getOrganizationId(), run.getTicketId());
        if (pullRequest != null) {
            linkPullRequest(run, pullRequest);
        }
        endForCall(run, AgentRunState.SUCCEEDED, null, null, AgentRunConstant.RUNNING_STATES);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FINISHED,
                runId, run.getTicketId(), run.getAgentUserId(), run.getKind());
        // A person may decide on the version while its plan run still runs; the decision then waited for
        // this end, so it is queued now, under the ticket row this finish holds.
        if (run.getKind() == AgentRunKind.PLAN && run.getTicketId() != null) {
            agentPlanReader.findLatest(run.getTicketId())
                    .ifPresent((AgentPlanVersionView plan) -> queueDecision(plan, false));
        }
        return responseOf(run);
    }

    @Override
    @Transactional
    public AgentRunResponse fail(User agent, UUID runId, AgentRunFailRequest request) {
        AgentRun run = runOfAgent(agent, runId);
        agentRunValidator.ensureRunning(run);

        lockTicketBeforeItsRuns(run.getOrganizationId(), run.getTicketId());
        endForCall(run, AgentRunState.FAILED, request.reason(), request.detail(), AgentRunConstant.RUNNING_STATES);
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FAILED_BY_SESSION,
                runId, run.getTicketId(), run.getAgentUserId(), request.reason());
        String sessionUrl = run.getSessionUrl() == null ? AgentRunConstant.NO_SESSION_URL : run.getSessionUrl();
        reportFailure(run, String.format(AgentRunConstant.COMMENT_RUN_FAILED, run.getKind(), request.reason(),
                sessionUrl));
        return responseOf(run);
    }

    @Override
    @Transactional
    public AgentRunResponse retry(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        // A run spends its owner's session usage and acts on the repository, so only a person starts one.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        AgentTicket ticket = ticketOfBoard(organizationId, boardId, ticketId);
        // A FIX or CI_FIX run Kaya held because the pull request changes agent configuration waits for a
        // person who read the diff; their retry releases it through the hold's own release.
        if (ticket.getStage() != AgentTicketStage.DONE && hasHeldRun(ticketId)) {
            AgentRun released = agentPullRequestServiceProvider.getObject()
                    .releaseHeldRun(user, organizationId, ticketId);
            return agentRunMapper.toResponse(released, runAgentReader.agentNameOf(released),
                    agentRunSessionLinker.sessionOf(released));
        }

        AgentRun last = newestRunToRetry(ticketId);
        // A retry queues the same agent again, on its owner's session usage. A run a send queues meanwhile
        // is open, so the read again below refuses rather than queues for another agent.
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, List.of(last.getAgentUserId()));
        if (last.getKind() == AgentRunKind.FIX) {
            // A review send may have queued a run between the read and the locks, so it is read again. The
            // fire of a queued FIX run may have held that run after the check above, which takes no lock; its
            // comments are then the pending fix again and the person has not seen the held paths, so a hold
            // found under the locks refuses the retry instead of queuing the same comments a second time.
            Optional<AgentPullRequest> held = lockAsAReviewSend(organizationId, boardId, ticketId)
                    .filter((AgentPullRequest pullRequest) -> pullRequest.getHeldRunKind() != null);
            if (ticket.getStage() != AgentTicketStage.DONE && held.isPresent()) {
                throw agentPullRequestValidator.heldDuringRetry(held.get());
            }
            last = newestRunToRetry(ticketId);
        }
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, last.getAgentUserId());
        if (ticket.getStage() == AgentTicketStage.DONE || !AgentRunConstant.RETRYABLE_STATES.contains(last.getState())) {
            throw agentRunValidator.nothingToRetry(ticketId);
        }
        // Work after a plan is built on the plan a person approved, never on one that lost its approval.
        if (last.getKind() != AgentRunKind.PLAN && (last.getPlanId() == null
                || agentPlanReader.findApproved(last.getPlanId()).isEmpty())) {
            throw agentRunValidator.nothingToRetry(ticketId);
        }
        Optional<UUID> ownerUserId = isAssignee(ticket, last.getAgentUserId())
                ? agentRoutineService.findFiringOwner(organizationId, last.getAgentUserId())
                : Optional.empty();
        if (ownerUserId.isEmpty()) {
            throw agentRunValidator.agentNotStartable(ticketId, last.getAgentUserId());
        }
        if (last.getKind() == AgentRunKind.PLAN) {
            ensurePlanRunCapNotReached(ticketId, last.getAgentUserId());
        }
        if (last.getKind() == AgentRunKind.CI_FIX) {
            agentPullRequestRepository.resetCiRounds(ticketId, AgentPullRequestState.OPEN, Instant.now(clock));
        }

        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(last.getAgentUserId())
                .agentOwnerUserId(ownerUserId.get())
                .kind(last.getKind())
                .planId(last.getPlanId())
                .reviewComments(last.getReviewComments() == null ? null : new ArrayList<>(last.getReviewComments()))
                .sentByUserId(last.getSentByUserId())
                .build());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(organizationId, last.getAgentUserId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_RETRIED,
                organizationId, ticketId, last.getAgentUserId(), last.getId(), run.getId(), run.getKind(), user.getId());
        return agentRunMapper.toResponse(run, runAgentReader.agentNameOf(run), agentRunSessionLinker.sessionOf(run));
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
    public AgentRunResponse startPlan(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID agentUserId) {
        // A run spends its owner's session usage and acts on the repository, so only a person starts one.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        // The row is taken before the ticket is read, so its status and runs hold until the run is stored.
        if (!agentTicketLock.lock(organizationId, ticketId)) {
            throw agentRunValidator.ticketNotInBoard(boardId, ticketId);
        }
        AgentTicket ticket = ticketOfBoard(organizationId, boardId, ticketId);
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, List.of(agentUserId));
        Optional<UUID> ownerUserId = isAssignee(ticket, agentUserId)
                ? agentRoutineService.findFiringOwner(organizationId, agentUserId)
                : Optional.empty();
        if (ownerUserId.isEmpty()) {
            throw agentRunValidator.agentNotStartable(ticketId, agentUserId);
        }
        agentRunValidator.ensureTicketInTodo(ticketId, ticket.getStage());
        // An approved plan is built, not planned again; a person retries the build instead.
        if (agentPlanReader.hasApproved(ticketId)) {
            throw agentRunValidator.planApproved(ticketId);
        }
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, agentUserId);
        ensurePlanRunCapNotReached(ticketId, agentUserId);

        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .agentUserId(agentUserId)
                .agentOwnerUserId(ownerUserId.get())
                .kind(AgentRunKind.PLAN)
                .build());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(organizationId, agentUserId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_RUN_STARTED_BY_USER,
                run.getId(), ticketId, agentUserId, user.getId());
        return agentRunMapper.toResponse(run, runAgentReader.agentNameOf(run), agentRunSessionLinker.sessionOf(run));
    }

    @Override
    @Transactional
    public AgentRunResponse cancelByUser(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID runId) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        ticketOfBoard(organizationId, boardId, ticketId);
        AgentRun run = agentRunRepository.findByIdAndOrganizationId(runId, organizationId)
                .filter((AgentRun candidate) -> ticketId.equals(candidate.getTicketId()))
                .orElseThrow(() -> agentRunValidator.runNotFound(runId, organizationId));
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

    /**
     * Takes the ticket row before any of its runs, the order a start keeps, and so does every call that
     * ends a run: a session's finish or fail, a person's cancel, a fire the vendor refused and a run whose
     * workflow has no published version. A ticket change writes its row only when
     * it flushes, so without this lock it would cancel the run first and then wait for the ticket row, while
     * a start holding that row waits for the run: a deadlock. A fail writes the ticket after the run, so
     * without the lock it would hold the run row while it waits for a ticket change that waits for the run.
     * A ticket deleted in the same transaction is not returned, but its row is already locked by that
     * change; a run whose ticket is gone has no row to lock.
     */
    private void lockTicketBeforeItsRuns(UUID organizationId, UUID ticketId) {
        agentTicketLock.lock(organizationId, ticketId);
    }

    /**
     * Takes the open pull request's row, then the ticket's, the order a review send takes them in. A FIX
     * retry queues review comments again, which a send may be queueing at the same moment. Under the same
     * locks, whichever comes second sees the other's run: the send finds that the newest run serving
     * comments has changed and refuses, or the retry finds a run open and refuses.
     *
     * The row may already sit in the persistence context as the check for a held run read it before the
     * lock, and the locking query does not overwrite it, so it is read again under the lock: a hold that a
     * fire stored while the retry waited is then seen.
     *
     * @return the open pull request as its row lock found it, or empty when the ticket has none
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_TICKET_NOT_FOUND when the
     *         ticket was deleted meanwhile
     */
    private Optional<AgentPullRequest> lockAsAReviewSend(UUID organizationId, UUID boardId, UUID ticketId) {
        Optional<AgentPullRequest> locked = agentPullRequestRepository
                .findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN)
                .flatMap((AgentPullRequest pullRequest) ->
                        agentPullRequestRepository.findByIdForUpdate(pullRequest.getId()));
        locked.ifPresent(entityManager::refresh);
        if (!agentTicketLock.lock(organizationId, ticketId)) {
            throw agentRunValidator.ticketNotInBoard(boardId, ticketId);
        }
        return locked.filter((AgentPullRequest pullRequest) -> pullRequest.getState() == AgentPullRequestState.OPEN);
    }

    /**
     * The ticket's newest run, the one a retry starts again.
     *
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOTHING_TO_RETRY
     *         when the ticket never had a run
     */
    private AgentRun newestRunToRetry(UUID ticketId) {
        return agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId)
                .orElseThrow(() -> agentRunValidator.nothingToRetry(ticketId));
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
    private AgentTicket ticketOfBoard(UUID organizationId, UUID boardId, UUID ticketId) {
        return agentTicketQueryService.findLiveOnBoard(organizationId, boardId, ticketId)
                .orElseThrow(() -> agentRunValidator.ticketNotInBoard(boardId, ticketId));
    }

    /**
     * Reads the repository and number of the pull request a BUILD run reports, and refuses one outside the
     * repository of the approved plan, so a build never links work in a repository nobody approved.
     */
    private PullRequestCoordinates pullRequestOf(AgentRun run, String pullRequestUrl) {
        Matcher matcher = AgentRunConstant.PULL_REQUEST_URL.matcher(pullRequestUrl);
        if (!matcher.matches()) {
            throw agentRunValidator.pullRequestUrlInvalid(run, pullRequestUrl);
        }
        String repository = matcher.group(1) + AgentRunConstant.REPOSITORY_SEPARATOR + matcher.group(2);
        AgentPlanVersion plan = Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanVersionRepository::findById)
                .orElseThrow(() -> agentRunValidator.planTextMissing(run));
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
        String repository = installedRepository(run, coordinates.repository());
        GithubPullRequestPayload pullRequest = githubClient.getPullRequest(repository, coordinates.number())
                .orElseThrow(() -> agentRunValidator.pullRequestNotFound(run, repository, coordinates.number()));
        agentRunValidator.ensurePullRequestNotFromFork(run, pullRequest.headRepository(), repository);
        agentRunValidator.ensurePullRequestOpen(run, pullRequest.state(), repository, coordinates.number());
        return new PullRequestOnGithub(repository, coordinates, pullRequest);
    }

    /**
     * The repository of the organization's GitHub App installation that the name names, as the installation
     * spells it. GitHub names are case-insensitive, so the name matches in any case. The installation lists
     * only the repositories an organization Owner gave it on GitHub, which an agent cannot change.
     *
     * @param run        the plan or build run, named in a refusal
     * @param repository the repository as "owner/name"
     * @return the installation's "owner/name" of that repository
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_GITHUB_NOT_CONFIGURED when
     *         the organization has no GitHub connection, or AGW_GITHUB_REPOSITORY_NOT_FOUND when the installation
     *         does not list the repository
     */
    private String installedRepository(AgentRun run, String repository) {
        UUID organizationId = run.getOrganizationId();
        if (!githubClient.isEnabledFor(organizationId)) {
            throw agentRunValidator.githubNotConfigured(run, organizationId);
        }
        return githubClient.listRepositories().stream()
                .map(GithubRepositoryPayload::fullName)
                .filter((String fullName) -> fullName.equalsIgnoreCase(repository))
                .findFirst()
                .orElseThrow(() -> agentRunValidator.githubRepositoryNotFound(run, repository));
    }

    /**
     * Links the pull request GitHub answered to the run's ticket. The caller holds the ticket row, so the
     * link and the run's end never wait on a ticket change that waits on them.
     */
    private void linkPullRequest(AgentRun run, PullRequestOnGithub found) {
        UUID organizationId = run.getOrganizationId();
        String repository = found.repository();
        PullRequestCoordinates coordinates = found.coordinates();
        GithubPullRequestPayload pullRequest = found.pullRequest();
        // Deleting the ticket cancels its open runs in the same transaction, so a ticket gone now means the
        // run ended meanwhile.
        AgentTicket ticket = findTicket(run).orElseThrow(
                () -> agentRunValidator.notRunning(agentRunRepository.findById(run.getId()).orElse(run)));
        agentRunValidator.ensurePullRequestBranch(run, pullRequest.headRef(),
                AgentRunQueryServiceImpl.branchOf(ticket));

        AgentPullRequest linked = AgentPullRequest.builder()
                .organizationId(organizationId)
                .ticketId(ticket.getId())
                .planId(coordinates.plan().getId())
                .agentRunId(run.getId())
                .repositoryFullName(repository)
                .number(coordinates.number())
                .url(pullRequest.url())
                .headBranch(pullRequest.headRef())
                .headSha(pullRequest.headSha())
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
        // Announced inside the transaction, so pull request approval knows the run's agent owners before
        // the link commits.
        applicationEventPublisher.publishEvent(new AgentPullRequestLinkedEvent(organizationId, repository,
                coordinates.number(), ticket.getId(), run.getId(), run.getAgentUserId(), run.getAgentOwnerUserId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PULL_REQUEST_LINKED,
                run.getId(), ticket.getId(), repository, coordinates.number());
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
        if (ended == 0) {
            throw agentRunValidator.notRunning(agentRunRepository.findById(run.getId()).orElse(run));
        }
        if (run.getState() == AgentRunState.RUNNING || run.getFiredAt() != null) {
            applicationEventPublisher.publishEvent(
                    new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
        }
    }

    /**
     * The ACTIVE repository of the organization's Kaya repository list that a plan's "owner/name" names on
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
        return agentRunRepository.findById(run.getId())
                .map((AgentRun stored) -> agentRunMapper.toResponse(stored, runAgentReader.agentNameOf(stored),
                        agentRunSessionLinker.sessionOf(stored)))
                .orElseThrow(() -> agentRunValidator.runNotFound(run.getId(), run.getOrganizationId()));
    }

    /**
     * Refuses a fourth PLAN run of a ticket within the window, counted in any state, so a ticket that keeps
     * failing or is reassigned in a loop stops spending sessions. The wait names when the oldest of them
     * leaves the window.
     */
    private void ensurePlanRunCapNotReached(UUID ticketId, UUID agentUserId) {
        Instant now = Instant.now(clock);
        Duration window = agentRunProperties.getPlanRunWindow();
        Instant since = now.minus(window);
        long planRuns = agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN, since);
        int maxPlanRuns = agentRunProperties.getMaxPlanRunsPerTicket();
        if (planRuns < maxPlanRuns) {
            return;
        }
        Duration retryAfter = agentRunRepository
                .findFirstByTicketIdAndKindAndCreatedAtAfterOrderByCreatedAtAsc(ticketId, AgentRunKind.PLAN, since)
                .map((AgentRun oldest) -> Duration.between(now, oldest.getCreatedAt().plus(window)))
                .filter((Duration wait) -> wait.compareTo(AgentRunConstant.MIN_RETRY_AFTER) > 0)
                .orElse(AgentRunConstant.MIN_RETRY_AFTER);
        agentRunValidator.ensurePlanRunCapNotReached(planRuns, maxPlanRuns, retryAfter, ticketId, agentUserId);
    }

    /**
     * Stores a new QUEUED run at once, so a run another transaction queued on the same ticket meanwhile is
     * refused here by the one-open-run index, as the same 409 as the check before it, and not at the commit.
     * The stored run is announced inside the transaction, so the ticket app's copy for pull request approval
     * commits with it.
     */
    private AgentRun storeQueued(AgentRun run) {
        AgentRun stored;
        try {
            stored = agentRunRepository.saveAndFlush(run);
        } catch (DataIntegrityViolationException exception) {
            agentRunValidator.ensureNoParallelRun(exception, run.getTicketId(), run.getAgentUserId());
            throw exception;
        }
        applicationEventPublisher.publishEvent(new AgentRunCreatedEvent(stored.getOrganizationId(),
                stored.getTicketId(), stored.getId(), stored.getAgentUserId(), stored.getAgentOwnerUserId()));
        return stored;
    }

    /**
     * Ends a claimed run as FAILED and reports it on its ticket. A run that ended meanwhile, by a cancel,
     * keeps that end and is not reported.
     */
    private void failClaimedRun(UUID runId, String reason, String commentFormat) {
        AgentRun run = agentRunRepository.findById(runId)
                .orElseThrow(() -> agentRunValidator.runNotFound(runId, null));
        lockTicketBeforeItsRuns(run.getOrganizationId(), run.getTicketId());
        if (end(run, AgentRunState.FAILED, reason) == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_ENDED_BEFORE_FIRE_RECORDED,
                    runId, reason);
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FAILED,
                runId, run.getTicketId(), run.getAgentUserId(), reason);
        reportFailure(run, String.format(commentFormat, run.getKind()));
    }

    /**
     * Moves the ticket of a failed run back to TODO and comments the failure in the agent's name, because a
     * comment needs a user as its author and the run is the agent's. A deleted ticket gets neither.
     */
    private void reportFailure(AgentRun run, String comment) {
        Optional<AgentTicket> ticket = findTicket(run);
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

    /**
     * Whether the current signed release of the run's repository delivers the workflow of the run's kind, the
     * file its brief names. The session follows that file as the release delivers it, which the delivery
     * restores when the branch changed it, so a run whose release lacks it cannot start: it ends as FAILED,
     * its ticket goes back to TODO with a comment that names the path, and a run that was fired frees its
     * agent's slot for the next run.
     *
     * @return true when the release delivers it; false when not, whether the run failed now or had ended before
     */
    private boolean workflowReleasedOrFail(AgentRun run) {
        String workflowPath = AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind());
        if (isReleased(run, workflowPath)) {
            return true;
        }
        lockTicketBeforeItsRuns(run.getOrganizationId(), run.getTicketId());
        if (end(run, AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED) == 0) {
            return false;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.RUN_WORKFLOW_NOT_PUBLISHED,
                run.getId(), run.getTicketId(), run.getAgentUserId(), workflowPath);
        reportFailure(run, String.format(AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, run.getKind(),
                workflowPath));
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

    /**
     * The ticket text a run's brief serves. A plan run serves the ticket as it reads now. A build or fix run
     * serves the text the approved plan's own run served, the text the approver read the plan against, so an
     * edit of the ticket after the approval never steers the build.
     */
    private ServedText servedTextOf(AgentRun run, AgentTicket ticket) {
        if (run.getKind() == AgentRunKind.PLAN) {
            return new ServedText(ticket.getTitle(), ticket.getDescription(),
                    AgentRunTicketText.sha256(ticket.getTitle(), ticket.getDescription()));
        }
        AgentRun planRun = Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanVersionRepository::findById)
                .map(AgentPlanVersion::getRunId)
                .flatMap(agentRunRepository::findById)
                .filter((AgentRun candidate) -> candidate.getServedSha256() != null)
                .orElseThrow(() -> agentRunValidator.planTextMissing(run));
        return new ServedText(planRun.getServedTitle(), planRun.getServedDescription(), planRun.getServedSha256());
    }

    private boolean hasHeldRun(UUID ticketId) {
        return agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN)
                .map(AgentPullRequest::getHeldRunKind)
                .isPresent();
    }

    private Optional<AgentTicket> findTicket(AgentRun run) {
        return run.getTicketId() == null ? Optional.empty() : agentTicketQueryService.findLive(run.getTicketId());
    }

    private boolean isAssignee(AgentTicket ticket, UUID userId) {
        return agentTicketQueryService.isAgentAssigned(ticket.getId(), userId);
    }

    private Optional<AgentRun> skipEnqueue(UUID organizationId, UUID ticketId, UUID userId, String reason) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.ENQUEUE_SKIPPED,
                organizationId, ticketId, userId, reason);
        return Optional.empty();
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
        Optional<AgentTicket> ticket = agentTicketQueryService.findLive(ticketId)
                .filter((AgentTicket found) -> found.getStage() != AgentTicketStage.DONE);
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
    private boolean queueBuild(AgentPlanVersionView plan, AgentTicket ticket, boolean bySweep) {
        if (agentRunRepository.existsByPlanIdAndKind(plan.row().getId(), AgentRunKind.BUILD)) {
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_ALREADY_QUEUED, bySweep);
            return false;
        }
        Optional<UUID> ownerUserId = fireableOwnerOf(plan, ticket, bySweep);
        if (ownerUserId.isEmpty()) {
            return false;
        }
        Optional<FileScopeOverlap.Overlap> overlap = fileScopeOverlap.findOverlap(plan.row());
        AgentRun run = storeQueued(AgentRun.builder()
                .organizationId(plan.row().getOrganizationId())
                .ticketId(plan.row().getTicketId())
                .agentUserId(plan.row().getAgentUserId())
                .agentOwnerUserId(ownerUserId.get())
                .kind(AgentRunKind.BUILD)
                .planId(plan.row().getId())
                .waitingForTicketId(overlap.map(FileScopeOverlap.Overlap::ticketId).orElse(null))
                .build());
        if (overlap.isPresent()) {
            UUID blockingTicketId = overlap.get().ticketId();
            String blockingKey = agentTicketQueryService.findLive(blockingTicketId)
                    .map(AgentTicket::getKey)
                    .orElse(blockingTicketId.toString());
            agentRunTicketReporter.comment(plan.row().getOrganizationId(), plan.row().getAgentUserId(), plan.row().getTicketId(),
                    String.format(AgentRunConstant.COMMENT_BUILD_WAITS, blockingKey,
                            String.join(AgentRunConstant.LIST_SEPARATOR, overlap.get().paths())));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.BUILD_WAITS,
                    run.getId(), plan.row().getTicketId(), blockingTicketId, overlap.get().paths());
            return true;
        }
        applicationEventPublisher.publishEvent(
                new AgentRunFireRequestedEvent(plan.row().getOrganizationId(), plan.row().getAgentUserId()));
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
    private boolean queueReplan(AgentPlanVersionView plan, AgentTicket ticket, boolean bySweep) {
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
                            rejected, agentRunTicketReporter.ticketRunsUrl(ticket.getBoardId(), ticketId)));
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_REJECTED_TOO_OFTEN, bySweep);
            return false;
        }
        int maxPlanRuns = agentRunProperties.getMaxPlanRunsPerTicket();
        long planRuns = agentRunRepository.countByTicketIdAndKindAndCreatedAtAfter(ticketId, AgentRunKind.PLAN,
                Instant.now(clock).minus(agentRunProperties.getPlanRunWindow()));
        if (planRuns >= maxPlanRuns) {
            agentRunTicketReporter.reportEnd(plan.row().getOrganizationId(), plan.row().getAgentUserId(), ticketId,
                    String.format(AgentRunConstant.COMMENT_PLAN_RUN_CAP_REACHED, plan.row().getVersionNumber(),
                            maxPlanRuns, agentRunTicketReporter.ticketRunsUrl(ticket.getBoardId(), ticketId)));
            skipDecision(plan, AgentRunServiceLogConstant.SKIP_PLAN_RUN_CAP_REACHED, bySweep);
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
    private Optional<UUID> fireableOwnerOf(AgentPlanVersionView plan, AgentTicket ticket, boolean bySweep) {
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
     * The pull request a BUILD run reports, read from its URL, with the approved plan it must belong to.
     */
    /**
     * A pull request as GitHub answered for a finish, with the repository as the installation spells it.
     */
    private record PullRequestOnGithub(String repository, PullRequestCoordinates coordinates,
                                       GithubPullRequestPayload pullRequest) {
    }

    private record PullRequestCoordinates(String repository, int number, AgentPlanVersion plan) {
    }

    /**
     * The ticket title and description a brief serves, with their SHA-256.
     */
    private record ServedText(String title, String description, String sha256) {
    }
}
