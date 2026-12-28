package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunSweepServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.FileScopeOverlap;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentReviewService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunSweepService;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Implementation of the sweep of agent runs. Every run is changed in its own short transaction by
 * a conditional update that names the state it read, so a start, a cancel or a sweep on another
 * instance that came first keeps its change, and the run is not reported twice. A change that frees
 * one of the agent's slots asks for its next fire after the commit.
 */
@Service
@RequiredArgsConstructor
public class AgentRunSweepServiceImpl implements AgentRunSweepService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunSweepServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentTicketReader agentTicketReader;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentPullRequestService agentPullRequestService;
    private final AgentPullRequestProperties agentPullRequestProperties;
    private final AgentRunTicketReporter agentRunTicketReporter;
    private final AgentTicketLock agentTicketLock;
    private final GithubClient githubClient;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;
    private final FileScopeOverlap fileScopeOverlap;
    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentRunService agentRunService;
    private final AgentReviewService agentReviewService;
    private final DutyQueryService dutyQueryService;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int recoverFires() {
        Instant now = clock.instant();
        Duration shortestWait = shorter(agentPullRequestProperties.getFireLostAfter(),
                agentPullRequestProperties.getRefireWait());
        int recovered = 0;
        for (AgentRun run : agentRunRepository.findAllByStateAndFiredAtBeforeOrderByFiredAtAsc(AgentRunState.QUEUED,
                now.minus(shortestWait))) {
            try {
                if (recoverFire(run, now)) {
                    recovered++;
                }
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other runs must still be swept, and the next sweep reads this run again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_FAILED,
                        e, run.getId());
            }
        }
        return recovered;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int endOverdueRuns() {
        Instant now = clock.instant();
        int ended = 0;
        for (AgentRun run : agentRunRepository.findAllByStateAndDeadlineAtBefore(AgentRunState.RUNNING, now)) {
            try {
                if (Boolean.TRUE.equals(transactionTemplate.execute((TransactionStatus status) -> timeOut(run)))) {
                    ended++;
                }
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other runs must still be swept, and the next sweep reads this run again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_FAILED,
                        e, run.getId());
            }
        }
        return ended;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int cancelOrphanRuns() {
        int cancelled = 0;
        for (AgentRun run : agentRunRepository.findAllByStateIn(AgentRunConstant.OPEN_STATES)) {
            try {
                if (Boolean.TRUE.equals(transactionTemplate.execute((TransactionStatus status) -> cancelOrphan(run)))) {
                    cancelled++;
                }
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other runs must still be swept, and the next sweep reads this run again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_FAILED,
                        e, run.getId());
            }
        }
        return cancelled;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int queueApprovedBuilds() {
        int queued = 0;
        for (AgentPlanVersion plan : agentPlanVersionRepository.findApprovedWithoutBuild(PlanReviewState.APPROVED,
                AgentRunKind.BUILD, AgentRunConstant.OPEN_STATES)) {
            try {
                if (agentRunService.queueApprovedBuild(plan.getOrganizationId(), plan.getTicketId(), plan.getId())) {
                    queued++;
                }
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other plans must still be queued, and the next sweep tries this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                        AgentRunSweepServiceLogConstant.APPROVED_BUILD_FAILED, e, plan.getId(), plan.getTicketId());
            }
        }
        return queued;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int fireQueuedRuns() {
        Set<AgentRunFireRequestedEvent> agents = new LinkedHashSet<>();
        // A merged or closed pull request ends the waits on its ticket at once; a build that failed or was
        // cancelled without one ends them here, so a waiting build starts once its files are free.
        for (AgentRun run : agentRunRepository.findAllByStateAndWaitingForTicketIdIsNotNull(AgentRunState.QUEUED)) {
            if (releaseWait(run)) {
                agents.add(new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
            }
        }
        for (AgentRun run : agentRunRepository.findAllByStateAndFiredAtIsNullAndWaitingForTicketIdIsNull(
                AgentRunState.QUEUED)) {
            agents.add(new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
        }
        int fired = 0;
        for (AgentRunFireRequestedEvent agent : agents) {
            try {
                transactionTemplate.executeWithoutResult((TransactionStatus status) ->
                        applicationEventPublisher.publishEvent(agent));
                fired++;
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other agents must still be fired, and the next sweep asks for this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.AGENT_FAILED,
                        e, agent.organizationId(), agent.agentUserId());
            }
        }
        return fired;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int reconcilePullRequests() {
        int read = 0;
        for (AgentPullRequest pullRequest :
                agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN)) {
            if (!githubClient.isEnabledFor(pullRequest.getOrganizationId())) {
                continue;
            }
            try {
                agentPullRequestService.reconcile(pullRequest.getId());
                read++;
                // Only after the read above settled the head, and counted first, because the read already succeeded.
                agentReviewService.followUpOnMerge(pullRequest.getId());
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other pull requests must still be read, and the next sweep reads this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.PULL_REQUEST_FAILED,
                        e, pullRequest.getId());
            }
        }
        return read;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int askForMissingReviews() {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.REVIEW_ASKS_STARTED);

        // Every open pull request of an agent run may wait for the reviewer agent's verdict on its head.
        List<AgentPullRequest> openPullRequests =
                agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN);
        // Ask for each head that still waits, each on its own, so one failure leaves the others to be asked for.
        int asked = askForEachWaitingHead(openPullRequests);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.REVIEW_ASKS_DONE,
                openPullRequests.size(), asked);
        return asked;
    }

    /**
     * Asks the reviewer agent for a review of each pull request whose head waits for a verdict, as
     * {@link AgentReviewService#askForMissingReview} decides. A pull request of an organization without the GitHub
     * integration cannot be read, so it is skipped, as {@link #reconcilePullRequests} skips it.
     *
     * @return the reviews asked for
     */
    private int askForEachWaitingHead(List<AgentPullRequest> openPullRequests) {
        int asked = 0;
        // Each pull request is asked for on its own.
        for (AgentPullRequest pullRequest : openPullRequests) {
            // Without the GitHub integration the pull request cannot be read.
            if (!githubClient.isEnabledFor(pullRequest.getOrganizationId())) {
                continue;
            }
            try {
                // A head that is not due, or that the rules ask no review for, is not asked for.
                if (agentReviewService.askForMissingReview(pullRequest)) {
                    asked++;
                }
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the other pull
                // requests must still be asked for, and the next sweep tries this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                        AgentRunSweepServiceLogConstant.REVIEW_ASK_FAILED, e, pullRequest.getId());
            }
        }
        return asked;
    }

    /**
     * Ends the wait of a run whose ticket waited for a build that ended without an open pull request.
     *
     * @return true when the wait ended now
     */
    private boolean releaseWait(AgentRun run) {
        try {
            Boolean released = transactionTemplate.execute((TransactionStatus status) ->
                    !fileScopeOverlap.isBuilding(run.getWaitingForTicketId())
                            && agentRunRepository.endWait(run.getId(), run.getWaitingForTicketId(),
                            AgentRunState.QUEUED, Instant.now(clock)) == 1);
            if (Boolean.TRUE.equals(released)) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.WAIT_RELEASED,
                        run.getId(), run.getWaitingForTicketId());
                return true;
            }
            return false;
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the other waits
            // must still be checked, and the next sweep checks this one again.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.WAIT_RELEASE_FAILED,
                    e, run.getId());
            return false;
        }
    }

    /**
     * A fire the vendor refused for its limit, or answered with a failure, is retried after the
     * refire wait; a fire with no answer or a FIRED answer is retried after the session's start
     * wait. A refusal for the limit does not count as a fire; the other fires do, and a run whose
     * fires are used up fails as lost. An UNAUTHORIZED answer ended the run when it was recorded.
     */
    private boolean recoverFire(AgentRun run, Instant now) {
        RoutineFireStatus status = run.getFireStatus();
        if (status == RoutineFireStatus.UNAUTHORIZED) {
            return false;
        }
        boolean refused = status == RoutineFireStatus.RATE_LIMITED || status == RoutineFireStatus.FAILED;
        Duration wait = refused ? agentPullRequestProperties.getRefireWait() : agentPullRequestProperties.getFireLostAfter();
        if (run.getFiredAt().isAfter(now.minus(wait))) {
            return false;
        }
        boolean rateLimited = status == RoutineFireStatus.RATE_LIMITED;
        boolean lost = !rateLimited && run.getFireCount() >= agentPullRequestProperties.getMaxFiresPerRun();
        Boolean changed = transactionTemplate.execute((TransactionStatus transaction) ->
                lost ? loseFire(run, now) : refire(run, rateLimited ? 1 : 0, now));
        return Boolean.TRUE.equals(changed);
    }

    private boolean refire(AgentRun run, int uncount, Instant now) {
        if (agentRunRepository.unfire(run.getId(), AgentRunState.QUEUED, run.getFiredAt(), uncount, now) == 0) {
            return false;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_REFIRED,
                run.getId(), run.getTicketId(), run.getFireStatus(), run.getFireCount());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(run.getOrganizationId(),
                run.getAgentUserId()));
        return true;
    }

    /**
     * Fails a run whose fires are used up without a start. The end names only QUEUED, so a session that
     * started after the sweep read the run keeps its run.
     */
    private boolean loseFire(AgentRun run, Instant now) {
        lockTicketOrDutyBeforeTheRun(run);
        if (agentRunRepository.end(run.getId(), AgentRunState.FAILED, AgentPullRequestConstant.REASON_FIRE_LOST, null,
                AgentRunConstant.QUEUED_STATES, now) == 0) {
            return false;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_FIRE_LOST,
                run.getId(), run.getTicketId(), run.getFireCount());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(run.getOrganizationId(),
                run.getAgentUserId()));
        agentRunTicketReporter.reportEnd(run.getOrganizationId(), run.getAgentUserId(), run.getTicketId(),
                String.format(AgentPullRequestConstant.COMMENT_FIRE_LOST, run.getKind(), run.getFireCount(),
                        sessionUrlOf(run)));
        return true;
    }

    private boolean timeOut(AgentRun run) {
        lockTicketOrDutyBeforeTheRun(run);
        if (agentRunRepository.end(run.getId(), AgentRunState.TIMED_OUT, AgentPullRequestConstant.REASON_DEADLINE_PASSED,
                null, AgentRunConstant.OPEN_STATES, clock.instant()) == 0) {
            return false;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_TIMED_OUT,
                run.getId(), run.getTicketId(), run.getKind(), run.getDeadlineAt());
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(run.getOrganizationId(),
                run.getAgentUserId()));
        agentRunTicketReporter.reportEnd(run.getOrganizationId(), run.getAgentUserId(), run.getTicketId(),
                String.format(AgentPullRequestConstant.COMMENT_TIMED_OUT, run.getKind(), sessionUrlOf(run)));
        return true;
    }

    /**
     * Cancels an open run whose ticket no longer wants it. The ticket is read inside the
     * transaction, because its assignees load lazily.
     */
    private boolean cancelOrphan(AgentRun run) {
        String reason = orphanReason(run);
        if (reason == null || agentRunRepository.end(run.getId(), AgentRunState.CANCELLED, reason, null,
                AgentRunConstant.OPEN_STATES, clock.instant()) == 0) {
            return false;
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunSweepServiceLogConstant.RUN_ORPHAN_CANCELLED,
                run.getId(), run.getTicketId(), reason);
        if (run.getState() == AgentRunState.RUNNING || run.getFiredAt() != null) {
            applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(run.getOrganizationId(),
                    run.getAgentUserId()));
        }
        return true;
    }

    /**
     * @return the reason to cancel the run, or null when its ticket still wants it or it is the run of a duty
     */
    private String orphanReason(AgentRun run) {
        // A duty run never had a ticket, so the missing ticket does not make it an orphan.
        if (run.getKind() == AgentRunKind.DUTY) {
            return null;
        }
        Optional<AgentTicketView> ticket = agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId());
        if (ticket.isEmpty()) {
            return AgentRunConstant.REASON_TICKET_DELETED;
        }
        if (ticket.get().stage() == AgentTicketStage.DONE) {
            return AgentRunConstant.REASON_TICKET_DONE;
        }
        if (agentTicketReader.isAgentAssigned(run.getOrganizationId(), run.getTicketId(), run.getAgentUserId())) {
            return null;
        }
        return AgentRunConstant.REASON_AGENT_UNASSIGNED;
    }

    /**
     * Takes the ticket row, or for a duty run the duty row, before the run row, the order a start and every
     * other call that ends a run keep. A time-out and a lost fire write the ticket after the run ends; without
     * this lock a person's change of the ticket, which takes the ticket row and then cancels its runs, would
     * wait for the run while the sweep waits for the ticket: a deadlock. A duty run has no ticket; its end waits
     * for a change of the duty that is being saved. A run whose ticket or duty is gone has no row to lock.
     */
    private void lockTicketOrDutyBeforeTheRun(AgentRun run) {
        if (run.getKind() == AgentRunKind.DUTY) {
            dutyQueryService.lockDuty(run.getOrganizationId(), run.getDutyId());
        } else {
            agentTicketLock.lock(run.getOrganizationId(), run.getTicketId());
        }
    }

    private static String sessionUrlOf(AgentRun run) {
        return run.getSessionUrl() != null ? run.getSessionUrl() : AgentRunConstant.NO_SESSION_URL;
    }

    private static Duration shorter(Duration first, Duration second) {
        return first.compareTo(second) <= 0 ? first : second;
    }
}
