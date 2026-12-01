package com.korur.oba.apps.kazan.agentrun.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.kazan.agentrun.event.AgentPlanDecidedEvent;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Queues the run a plan decision asks for once the decision has committed: a BUILD run for an approved
 * version, a new PLAN run for a rejected one. The queue publishes the fire, which
 * {@link AgentRunFireListener} sends after this transaction commits.
 *
 * It runs on the routine executor, so the person's request does not wait for it. A failure is logged at
 * error and not re-thrown: the decision has committed and stays, and the ticket shows it with no new run,
 * where a person presses Retry or Start.
 */
@Component
@RequiredArgsConstructor
public class AgentPlanDecisionListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPlanDecisionListener.class);

    private final AgentRunService agentRunService;
    private final LoggingService loggingService;

    /**
     * Queues the run of a committed decision.
     *
     * @param event the committed decision
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPlanDecided(AgentPlanDecidedEvent event) {
        try {
            agentRunService.queueAfterDecision(event.ticketId(), event.planId());
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.DECISION_FAILED,
                    failure, event.organizationId(), event.planId());
        }
    }
}
