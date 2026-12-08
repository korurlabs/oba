package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.helper.AgentRunDrillReporterLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentDrillSessionEnd;
import com.korur.oba.shrine.agent.event.AgentDrillRunSessionEndedEvent;
import com.korur.oba.shrine.agent.service.AgentDrillRunReader;

/**
 * Keeps the compliance app's drill run in step with the DRILL run that executes it: it takes the drill run's
 * row before the agent run's row is changed, and it reports every end of the DRILL run with an
 * {@link AgentDrillRunSessionEndedEvent}, so a session that ends without completing the drill run fails it.
 *
 * The compliance app cancels a drill run by locking the drill run row and then cancelling its agent run. A
 * DRILL run that ended by locking the agent run row first and then had the compliance app write the drill run
 * would wait for the drill run row while the cancel waits for the agent run: a deadlock. So every end of a
 * DRILL run locks the drill run first, through {@link AgentDrillRunReader#lock}, which the compliance app
 * answers inside the caller's transaction.
 *
 * Both methods do nothing for a run of another kind, so a ticket run passes through them unchanged.
 * Used by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunServiceImpl} and
 * {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunSweepServiceImpl}.
 */
@Component
@RequiredArgsConstructor
public class AgentRunDrillReporter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunDrillReporter.class);

    private final AgentDrillRunReader agentDrillRunReader;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    /**
     * Locks the row of the drill run a DRILL run executes, before the caller changes the run. Must run inside
     * the caller's read-write transaction.
     *
     * @param run the run about to change
     */
    public void lockDrillRun(AgentRun run) {
        if (!isDrillRunOf(run)) {
            return;
        }
        agentDrillRunReader.lock(run.getOrganizationId(), run.getDrillRunId());
    }

    /**
     * Reports that a DRILL run ended now, in the transaction of the end. A drill run whose row was removed has
     * nobody to tell, and the skip is logged.
     *
     * @param run    the run as it was read before the end
     * @param state  the final state the run ended in
     * @param reason the reason code the run recorded; null for SUCCEEDED
     * @param detail the free text of a session's fail; null otherwise
     */
    public void reportEnd(AgentRun run, AgentRunState state, String reason, String detail) {
        if (run.getKind() != AgentRunKind.DRILL) {
            return;
        }
        AgentDrillSessionEnd end = sessionEndOf(state);
        if (run.getDrillRunId() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER,
                    AgentRunDrillReporterLogConstant.SESSION_END_SKIPPED_DRILL_RUN_GONE, run.getId(), end);
            return;
        }
        applicationEventPublisher.publishEvent(new AgentDrillRunSessionEndedEvent(run.getOrganizationId(),
                run.getDrillRunId(), end, reason, detail));
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunDrillReporterLogConstant.SESSION_END_REPORTED,
                run.getId(), run.getDrillRunId(), end, reason);
    }

    private static boolean isDrillRunOf(AgentRun run) {
        return run.getKind() == AgentRunKind.DRILL && run.getDrillRunId() != null;
    }

    /**
     * The end the compliance app reads for a final state of the run. An open state never ends a run.
     */
    private static AgentDrillSessionEnd sessionEndOf(AgentRunState state) {
        return switch (state) {
            case SUCCEEDED -> AgentDrillSessionEnd.SUCCEEDED;
            case FAILED -> AgentDrillSessionEnd.FAILED;
            case TIMED_OUT -> AgentDrillSessionEnd.TIMED_OUT;
            case CANCELLED -> AgentDrillSessionEnd.CANCELLED;
            case QUEUED, RUNNING -> throw new IllegalStateException(
                    String.format(AgentRunDrillReporterLogConstant.OPEN_STATE_IS_NO_END, state));
        };
    }
}
