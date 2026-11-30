package com.korur.oba.apps.kazan.agentrun.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kazan.agentrun.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.kazan.agentrun.constant.service.AgentWorkflowServiceLogConstant;
import com.korur.oba.apps.kazan.agentrun.dto.AgentRunFireClaim;
import com.korur.oba.apps.kazan.agentrun.dto.AgentRunFireText;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.agentrun.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPlanState;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunState;
import com.korur.oba.apps.kazan.agentrun.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kazan.agentrun.helper.AgentRunTicketText;
import com.korur.oba.apps.kazan.agentrun.listener.AgentRunFireListener;
import com.korur.oba.apps.kazan.agentrun.properties.AgentRunProperties;
import com.korur.oba.apps.kazan.agentrun.repository.AgentPlanRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunService;
import com.korur.oba.apps.kazan.agentrun.service.AgentWorkflowVersionQueryService;
import com.korur.oba.apps.kazan.agentrun.validator.AgentRunValidator;
import com.korur.oba.apps.kazan.agentrun.validator.AgentWorkflowVersionValidator;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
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
    private final AgentPlanRepository agentPlanRepository;
    private final AgentRunValidator agentRunValidator;
    private final AgentWorkflowVersionQueryService agentWorkflowVersionQueryService;
    private final AgentWorkflowVersionValidator agentWorkflowVersionValidator;
    private final AgentRunProperties agentRunProperties;
    private final AgentRoutineService agentRoutineService;
    private final TicketQueryService ticketQueryService;
    private final TicketService ticketService;
    private final CommentService commentService;
    private final UserQueryService userQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;
    private final LoggingService loggingService;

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
        Optional<Ticket> ticket = ticketQueryService.findEntityById(ticketId);
        if (ticket.isEmpty() || !organizationId.equals(ticket.get().getBoard().getOrganizationId())) {
            return skipEnqueue(organizationId, ticketId, agentUserId,
                    AgentRunServiceLogConstant.SKIP_TICKET_OF_OTHER_ORGANIZATION);
        }
        if (ticket.get().getStatus() != TicketStatus.TODO) {
            return skipEnqueue(organizationId, ticketId, agentUserId, AgentRunServiceLogConstant.SKIP_TICKET_NOT_TODO);
        }
        // An approved plan is built, not planned again; a person retries the build instead.
        if (agentPlanRepository.existsByTicketIdAndState(ticketId, AgentPlanState.APPROVED)) {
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
            Optional<Ticket> ticket = findTicket(run);
            if (ticket.isEmpty()) {
                cancel(run, AgentRunConstant.REASON_TICKET_DELETED);
                continue;
            }
            if (activeWorkflowOrFail(run).isEmpty()) {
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
        agentRunRepository.recordFire(runId, result.status(), result.sessionUrl(), Instant.now(clock));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FIRE_RECORDED,
                runId, result.status(), result.httpStatus());
        // A refused secret stays refused until an ADMIN rotates it, so the run ends now instead of waiting
        // for a refire that would meet the same answer.
        if (result.status() == RoutineFireStatus.UNAUTHORIZED) {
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
     */
    @Override
    @Transactional(noRollbackFor = ConflictException.class)
    public AgentRun start(User agent, UUID runId, String sessionId, String sessionUrl) {
        UUID organizationId = agent.getAgentDetail() == null ? null : agent.getAgentDetail().getOrganizationId();
        Optional<AgentRun> found = organizationId == null ? Optional.empty()
                : agentRunRepository.findByIdAndOrganizationId(runId, organizationId);
        AgentRun run = found.orElseThrow(() -> agentRunValidator.runNotFound(runId, organizationId));
        agentRunValidator.ensureRunOfCaller(run, agent.getId());
        if (run.getState() != AgentRunState.QUEUED) {
            throw agentRunValidator.notQueued(run);
        }

        Optional<Ticket> ticket = findTicket(run);
        if (ticket.isEmpty() || ticket.get().getStatus() == TicketStatus.DONE
                || !isAssignee(ticket.get(), agent.getId())) {
            cancel(run, AgentRunConstant.REASON_TICKET_CLOSED);
            throw agentRunValidator.ticketClosed(run);
        }
        AgentWorkflowVersion workflow = activeWorkflowOrFail(run).orElseThrow(() -> agentWorkflowVersionValidator
                .workflowNotPublished(run, AgentWorkflowConstant.WORKFLOW_OF_KIND.get(run.getKind())));

        ServedText served = servedTextOf(run, ticket.get());
        Instant now = Instant.now(clock);
        int started = agentRunRepository.start(runId, AgentRunState.QUEUED, AgentRunState.RUNNING, now,
                now.plus(agentRunProperties.deadlineOf(run.getKind())), sessionId, sessionUrl, served.title(),
                served.description(), served.sha256());
        if (started == 0) {
            // Another start or a cancel came first; the update cleared the loaded run, so read it again.
            throw agentRunValidator.notQueued(agentRunRepository.findById(runId).orElse(run));
        }
        agentRunRepository.recordWorkflowVersion(runId, workflow.getId());

        Set<TicketStatus> leftStatuses = run.getKind() == AgentRunKind.FIX || run.getKind() == AgentRunKind.CI_FIX
                ? AgentRunConstant.STATUSES_LEFT_ON_FIX_START
                : AgentRunConstant.STATUSES_LEFT_ON_START;
        ticketService.moveForAgentRun(run.getTicketId(), agent.getId(), leftStatuses, TicketStatus.IN_PROGRESS);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_STARTED,
                runId, agent.getId(), run.getKind(), sessionId);
        return agentRunRepository.findById(runId).orElseThrow(() -> agentRunValidator.runNotFound(runId, organizationId));
    }

    @Override
    @Transactional
    public void cancelOpenRunsOf(UUID ticketId, Collection<UUID> agentUserIds, String reason) {
        for (AgentRun run : agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)) {
            if (agentUserIds.contains(run.getAgentUserId())) {
                cancel(run, reason);
            }
        }
    }

    @Override
    @Transactional
    public void cancelOpenRuns(UUID ticketId, String reason) {
        for (AgentRun run : agentRunRepository.findAllByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)) {
            cancel(run, reason);
        }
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
     * Ends a claimed run as FAILED and reports it on its ticket. A run that ended meanwhile, by a cancel,
     * keeps that end and is not reported.
     */
    private void failClaimedRun(UUID runId, String reason, String commentFormat) {
        AgentRun run = agentRunRepository.findById(runId)
                .orElseThrow(() -> agentRunValidator.runNotFound(runId, null));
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
        Optional<Ticket> ticket = findTicket(run);
        if (ticket.isEmpty()) {
            return;
        }
        ticketService.moveForAgentRun(run.getTicketId(), run.getAgentUserId(),
                AgentRunConstant.STATUSES_RESET_ON_FAILURE, TicketStatus.TODO);
        Optional<User> agent = userQueryService.findAgent(run.getOrganizationId(), run.getAgentUserId());
        if (agent.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.RUN_FAILURE_NOT_COMMENTED,
                    run.getId(), run.getTicketId(), run.getAgentUserId());
            return;
        }
        commentService.createAgentComment(agent.get(), ticket.get(), comment);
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
     * The active version of the workflow a run of this kind follows, which its brief serves. A session never
     * reads its workflow from its own checkout, which the branch it works on may have changed, so a run whose
     * workflow has no published version cannot start: it ends as FAILED, its ticket goes back to TODO with a
     * comment that names the workflow, and a run that was fired frees its agent's slot for the next run.
     *
     * @return the active version; empty when there is none, whether the run failed now or had ended before
     */
    private Optional<AgentWorkflowVersion> activeWorkflowOrFail(AgentRun run) {
        Optional<AgentWorkflowVersion> workflow =
                agentWorkflowVersionQueryService.findActive(run.getOrganizationId(), run.getKind());
        if (workflow.isPresent()
                || end(run, AgentRunState.FAILED, AgentWorkflowConstant.REASON_WORKFLOW_NOT_PUBLISHED) == 0) {
            return workflow;
        }
        String workflowName = AgentWorkflowConstant.WORKFLOW_OF_KIND.get(run.getKind());
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.RUN_WORKFLOW_NOT_PUBLISHED,
                run.getId(), run.getTicketId(), run.getAgentUserId(), workflowName);
        reportFailure(run, String.format(AgentWorkflowConstant.COMMENT_WORKFLOW_NOT_PUBLISHED, run.getKind(),
                workflowName));
        if (run.getFiredAt() != null) {
            applicationEventPublisher.publishEvent(
                    new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
        }
        return workflow;
    }

    /**
     * The ticket text a run's brief serves. A plan run serves the ticket as it reads now. A build or fix run
     * serves the text the approved plan's own run served, the text the approver read the plan against, so an
     * edit of the ticket after the approval never steers the build.
     */
    private ServedText servedTextOf(AgentRun run, Ticket ticket) {
        if (run.getKind() == AgentRunKind.PLAN) {
            return new ServedText(ticket.getTitle(), ticket.getDescription(),
                    AgentRunTicketText.sha256(ticket.getTitle(), ticket.getDescription()));
        }
        AgentRun planRun = Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanRepository::findById)
                .map(AgentPlan::getRunId)
                .flatMap(agentRunRepository::findById)
                .filter((AgentRun candidate) -> candidate.getServedSha256() != null)
                .orElseThrow(() -> agentRunValidator.planTextMissing(run));
        return new ServedText(planRun.getServedTitle(), planRun.getServedDescription(), planRun.getServedSha256());
    }

    private Optional<Ticket> findTicket(AgentRun run) {
        return run.getTicketId() == null ? Optional.empty() : ticketQueryService.findEntityById(run.getTicketId());
    }

    private static boolean isAssignee(Ticket ticket, UUID userId) {
        for (TicketAssignee assignee : ticket.getAssignees()) {
            if (assignee.getUser() != null && userId.equals(assignee.getUser().getId())) {
                return true;
            }
        }
        return false;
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
     * The ticket title and description a brief serves, with their SHA-256.
     */
    private record ServedText(String title, String description, String sha256) {
    }
}
