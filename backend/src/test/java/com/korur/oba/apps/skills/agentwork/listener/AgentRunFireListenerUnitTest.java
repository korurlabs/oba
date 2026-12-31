package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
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
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;

@ExtendWith(MockitoExtension.class)
class AgentRunFireListenerUnitTest {

    private static final String SESSION_URL = "https://claude.ai/code/session_01AbC";

    @Mock
    private AgentRunService agentRunService;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentRunFireListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final AgentRunFireRequestedEvent event = new AgentRunFireRequestedEvent(organizationId, agentId);

    private AgentRunFireClaim claim(String fireText) {
        return new AgentRunFireClaim(UUID.randomUUID(), fireText);
    }

    /**
     * While the vendor starts a session for each fire, the round fires both claimed runs with their own fire text,
     * records each answer, and claims a third time, stopping when the claim finds no run left to fire.
     */
    @Test
    void onFireRequested_sessionsStart_firesUntilTheClaimStops() {
        AgentRunFireClaim first = claim("{\"runId\":1}");
        AgentRunFireClaim second = claim("{\"runId\":2}");
        when(agentRunService.claimNextFire(organizationId, agentId))
                .thenReturn(Optional.of(first), Optional.of(second), Optional.empty());
        RoutineFireResult fired = new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session_01AbC", SESSION_URL);
        when(agentRoutineService.fire(eq(organizationId), eq(agentId), any())).thenReturn(Optional.of(fired));

        listener.onFireRequested(event);

        verify(agentRoutineService).fire(organizationId, agentId, first.fireText());
        verify(agentRoutineService).fire(organizationId, agentId, second.fireText());
        verify(agentRunService).recordFire(first.runId(), fired);
        verify(agentRunService).recordFire(second.runId(), fired);
        verify(agentRunService, times(3)).claimNextFire(organizationId, agentId);
    }

    /**
     * When the claim finds no run of the agent to fire, the round ends without calling the agent's routine.
     */
    @Test
    void onFireRequested_nothingToClaim_callsNoRoutine() {
        when(agentRunService.claimNextFire(organizationId, agentId)).thenReturn(Optional.empty());

        listener.onFireRequested(event);

        verify(agentRoutineService, never()).fire(any(), any(), any());
    }

    // A rate limit would meet the next run too, so the round stops after recording it.
    /**
     * A fire the vendor refuses for its rate limit is recorded on the claimed run, and the round claims no further run.
     */
    @Test
    void onFireRequested_rateLimited_recordsItAndStopsTheRound() {
        AgentRunFireClaim first = claim("{}");
        when(agentRunService.claimNextFire(organizationId, agentId)).thenReturn(Optional.of(first));
        RoutineFireResult limited = new RoutineFireResult(RoutineFireStatus.RATE_LIMITED, 429, null, null);
        when(agentRoutineService.fire(organizationId, agentId, first.fireText())).thenReturn(Optional.of(limited));

        listener.onFireRequested(event);

        verify(agentRunService).recordFire(first.runId(), limited);
        verify(agentRunService, times(1)).claimNextFire(organizationId, agentId);
    }

    /**
     * When the routine service gives no answer because the agent can no longer be fired, the claimed run fails as
     * unfireable, no fire is recorded, and the round claims no further run.
     */
    @Test
    void onFireRequested_agentNoLongerFireable_failsTheRunAndStopsTheRound() {
        AgentRunFireClaim first = claim("{}");
        when(agentRunService.claimNextFire(organizationId, agentId)).thenReturn(Optional.of(first));
        when(agentRoutineService.fire(organizationId, agentId, first.fireText())).thenReturn(Optional.empty());

        listener.onFireRequested(event);

        verify(agentRunService).failUnfireable(first.runId());
        verify(agentRunService, never()).recordFire(any(), any());
        verify(agentRunService, times(1)).claimNextFire(organizationId, agentId);
    }

    // The ticket change that asked for the fire has committed; a failure is logged with the run, not thrown.
    /**
     * A fire that throws is not re-thrown: it is logged at error with the organization, the agent and the claimed run,
     * no fire is recorded, and the round stops.
     */
    @Test
    void onFireRequested_fireThrows_logsTheRunAtErrorAndStops() {
        AgentRunFireClaim first = claim("{}");
        IllegalStateException failure = new IllegalStateException("vendor down");
        when(agentRunService.claimNextFire(organizationId, agentId)).thenReturn(Optional.of(first));
        when(agentRoutineService.fire(organizationId, agentId, first.fireText())).thenThrow(failure);

        assertThatCode(() -> listener.onFireRequested(event)).doesNotThrowAnyException();

        verify(loggingService).error(any(), eq(LogLayer.HANDLER), eq(AgentRunListenerLogConstant.FIRE_FAILED),
                eq(failure), eq(organizationId), eq(agentId), eq(first.runId()));
        verify(agentRunService, never()).recordFire(any(), any());
    }

    /**
     * A claim that throws is not re-thrown from the listener: the failed round is logged at error with the organization
     * and the agent.
     */
    @Test
    void onFireRequested_claimThrows_logsTheRoundAtError() {
        IllegalStateException failure = new IllegalStateException("database down");
        when(agentRunService.claimNextFire(organizationId, agentId)).thenThrow(failure);

        assertThatCode(() -> listener.onFireRequested(event)).doesNotThrowAnyException();

        verify(loggingService).error(any(), eq(LogLayer.HANDLER), eq(AgentRunListenerLogConstant.FIRE_ROUND_FAILED),
                eq(failure), eq(organizationId), eq(agentId));
    }

    // A session must never look for a run that is not stored, and no request waits for the vendor.
    /**
     * The listener method is annotated to run only after the transaction that asked for the fire commits, and
     * asynchronously on the routine executor.
     */
    @Test
    void onFireRequested_runsAfterTheCommitOnTheRoutineExecutor() throws NoSuchMethodException {
        Method method = AgentRunFireListener.class.getMethod("onFireRequested", AgentRunFireRequestedEvent.class);

        assertThat(method.getAnnotation(TransactionalEventListener.class).phase())
                .isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(method.getAnnotation(Async.class).value()).isEqualTo(RoutineConstant.EXECUTOR_BEAN_NAME);
    }
}
