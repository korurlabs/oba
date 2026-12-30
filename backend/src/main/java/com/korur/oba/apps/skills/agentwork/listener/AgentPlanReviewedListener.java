package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.plan.event.AgentPlanReviewedEvent;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Queues the run a decision on an AGENT plan asks for once the decision has committed: a BUILD run for an
 * approved version, a new PLAN run for a version a person sent back. The queue publishes the fire, which
 * {@link AgentRunFireListener} sends after this transaction commits.
 *
 * It runs on the routine executor, so the person's request does not wait for it. A failure is logged at
 * error and not re-thrown: the decision has committed and stays, and no caller waits for the result. The
 * sweep queues the BUILD run of an approved version that never got one; after a request for changes, a
 * person moves the ticket back to TODO and presses Start.
 */
@Component
@RequiredArgsConstructor
public class AgentPlanReviewedListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPlanReviewedListener.class);

    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentRunService agentRunService;
    private final LoggingService loggingService;

    /**
     * Queues the run of a committed decision.
     *
     * @param event the committed decision
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentPlanReviewed(AgentPlanReviewedEvent event) {
        try {
            agentPlanVersionRepository.findByPlanVersionId(event.versionId())
                    .ifPresent((AgentPlanVersion version) ->
                            agentRunService.queueAfterDecision(version.getOrganizationId(), version.getTicketId(),
                                    version.getId()));
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the decision has
            // committed and an async listener has no caller to rethrow to, and the sweep queues the build of
            // an approved version whose run was never queued.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.DECISION_FAILED,
                    failure, event.organizationId(), event.planId());
        }
    }
}
