package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.skills.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;

/**
 * Fires an agent's queued runs once the transaction that queued a run or ended one has committed. Each
 * fire is claim, call, record: {@link AgentRunService#claimNextFire} marks the next run as fired in its
 * own transaction, {@link AgentRoutineService#fire} calls the vendor with no transaction open, and
 * {@link AgentRunService#recordFire} stores the answer in another. The round goes on while the vendor
 * starts sessions; the claim stops it when the agent has no free slot or fire left.
 *
 * It runs on the routine executor, so no request waits for the vendor. A failure is logged at error and
 * not re-thrown: the change that asked for the fire has committed and stays, and a run that was claimed
 * but not recorded stays QUEUED, where the sweeper refires it.
 */
@Component
@RequiredArgsConstructor
public class AgentRunFireListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunFireListener.class);

    private final AgentRunService agentRunService;
    private final AgentRoutineService agentRoutineService;
    private final LoggingService loggingService;

    /**
     * Fires the agent's queued runs, in the order of the claim, until one is not accepted or none may be
     * fired now.
     *
     * @param event the committed change that queued or ended a run of the agent
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFireRequested(AgentRunFireRequestedEvent event) {
        try {
            boolean fireNext = true;
            while (fireNext) {
                fireNext = fireNext(event);
            }
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.FIRE_ROUND_FAILED,
                    failure, event.organizationId(), event.agentUserId());
        }
    }

    /**
     * Fires the agent's next run.
     *
     * A refused fire stops the round: a rate limit or a vendor failure would meet the next run too, and a
     * refused secret or an agent that no longer qualifies ends the run, which the next run would meet as
     * well.
     *
     * @return true when a session started and the next run may be fired
     */
    private boolean fireNext(AgentRunFireRequestedEvent event) {
        Optional<AgentRunFireClaim> claim = agentRunService.claimNextFire(event.organizationId(), event.agentUserId());
        if (claim.isEmpty()) {
            return false;
        }
        UUID runId = claim.get().runId();
        try {
            Optional<RoutineFireResult> result = agentRoutineService.fire(
                    event.organizationId(), event.agentUserId(), claim.get().fireText());
            if (result.isEmpty()) {
                agentRunService.failUnfireable(runId);
                return false;
            }
            agentRunService.recordFire(runId, result.get());
            return result.get().status() == RoutineFireStatus.FIRED;
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.FIRE_FAILED,
                    failure, event.organizationId(), event.agentUserId(), runId);
            return false;
        }
    }
}
