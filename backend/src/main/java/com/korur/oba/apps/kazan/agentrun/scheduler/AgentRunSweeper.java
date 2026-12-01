package com.korur.oba.apps.kazan.agentrun.scheduler;

// 1. Framework-level
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.function.IntSupplier;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kazan.agentrun.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunSweepService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kazan.agentrun.constant.scheduler.AgentRunSweeperLogConstant.*;

/**
 * Sweeps agent runs every 5 minutes, so nothing hangs silently: a fire that started no session is
 * repeated once and then fails as lost, a run past its deadline times out, a run whose ticket is
 * gone, DONE or unassigned is cancelled, an approved plan whose BUILD run was never queued gets it,
 * a queued run held back by the busy cap or the fire budget is fired once there is room, and every
 * open pull request of an agent run is read on GitHub to catch a lost delivery.
 *
 * Every instance runs the sweep: each change is a conditional update that names the state it read,
 * so a second instance finds the run changed and does nothing. A step that fails is logged as an
 * error and the next steps still run; the next sweep repeats it.
 */
@Component
@RequiredArgsConstructor
public class AgentRunSweeper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunSweeper.class);

    private final AgentRunSweepService agentRunSweepService;
    private final AgentPullRequestProperties agentPullRequestProperties;
    private final LoggingService loggingService;

    /**
     * Logs once that the sweep runs and how often.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void logStateOnApplicationReady() {
        if (agentPullRequestProperties.isSweepEnabled()) {
            loggingService.info(LOG_PREFIX, LogLayer.SCHEDULER, ENABLED, AgentPullRequestConstant.SWEEP_INTERVAL);
        } else {
            loggingService.warn(LOG_PREFIX, LogLayer.SCHEDULER, DISABLED);
        }
    }

    /**
     * Runs every step of the sweep.
     */
    @Scheduled(fixedDelayString = AgentPullRequestConstant.SWEEP_INTERVAL,
            initialDelayString = AgentPullRequestConstant.SWEEP_INTERVAL)
    public void sweep() {
        if (!agentPullRequestProperties.isSweepEnabled()) {
            return;
        }
        int recovered = step(STEP_RECOVER_FIRES, agentRunSweepService::recoverFires);
        int timedOut = step(STEP_END_OVERDUE_RUNS, agentRunSweepService::endOverdueRuns);
        int cancelled = step(STEP_CANCEL_ORPHAN_RUNS, agentRunSweepService::cancelOrphanRuns);
        int builds = step(STEP_QUEUE_APPROVED_BUILDS, agentRunSweepService::queueApprovedBuilds);
        int fired = step(STEP_FIRE_QUEUED_RUNS, agentRunSweepService::fireQueuedRuns);
        int pullRequests = step(STEP_RECONCILE_PULL_REQUESTS, agentRunSweepService::reconcilePullRequests);
        loggingService.debug(LOG_PREFIX, LogLayer.SCHEDULER, SWEPT, recovered, timedOut, cancelled, builds, fired,
                pullRequests);
    }

    private int step(String name, IntSupplier step) {
        try {
            return step.getAsInt();
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a
            // scheduled job has no caller to rethrow to, the later steps must still run, and the
            // next sweep repeats this one.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, STEP_FAILED, e, name);
            return 0;
        }
    }
}
