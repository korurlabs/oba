package com.korur.oba.apps.kazan.agentrun.listener;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.kazan.agentrun.event.AgentPlanDecidedEvent;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The listener only forwards a committed decision to {@link AgentRunService#queueAfterDecision}. Which
 * decisions queue a run (approved newest version, no open run, ticket not DONE, build not queued yet) is
 * decided there and is covered by {@code AgentRunServiceImplUnitTest}.
 */
@ExtendWith(MockitoExtension.class)
class AgentPlanDecisionListenerUnitTest {

    @Mock
    private AgentRunService agentRunService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentPlanDecisionListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final AgentPlanDecidedEvent event = new AgentPlanDecidedEvent(organizationId, ticketId, planId);

    @Test
    void onPlanDecided_committedDecision_queuesTheRunOfThatTicketAndPlanOnce() {
        listener.onPlanDecided(event);

        verify(agentRunService).queueAfterDecision(ticketId, planId);
        verifyNoMoreInteractions(agentRunService);
        verifyNoInteractions(loggingService);
    }

    // The service answers a repeated event with a skip, so each delivery is one call and the listener adds
    // no state of its own that could queue a second run or hide the first.
    @Test
    void onPlanDecided_sameEventDeliveredTwice_forwardsEachDeliveryToTheServiceUnchanged() {
        listener.onPlanDecided(event);
        listener.onPlanDecided(event);

        verify(agentRunService, times(2)).queueAfterDecision(ticketId, planId);
        verifyNoMoreInteractions(agentRunService);
    }

    @Test
    void onPlanDecided_twoDecisionsOfOneTicket_forwardsEachPlanInOrder() {
        UUID laterPlanId = UUID.randomUUID();

        listener.onPlanDecided(event);
        listener.onPlanDecided(new AgentPlanDecidedEvent(organizationId, ticketId, laterPlanId));

        InOrder order = inOrder(agentRunService);
        order.verify(agentRunService).queueAfterDecision(ticketId, planId);
        order.verify(agentRunService).queueAfterDecision(ticketId, laterPlanId);
    }

    // The decision has committed and stays; the failure is logged with the exception, never dropped.
    @Test
    void onPlanDecided_queueThrows_logsTheDecisionAtErrorWithTheCause() {
        IllegalStateException failure = new IllegalStateException("database down");
        doThrow(failure).when(agentRunService).queueAfterDecision(ticketId, planId);

        assertThatCode(() -> listener.onPlanDecided(event)).doesNotThrowAnyException();

        verify(loggingService).error(any(), eq(LogLayer.HANDLER), eq(AgentRunListenerLogConstant.DECISION_FAILED),
                eq(failure), eq(organizationId), eq(planId));
    }

    @Test
    void onPlanDecided_queueThrowsOnOneEvent_nextEventIsStillForwarded() {
        UUID laterPlanId = UUID.randomUUID();
        doThrow(new IllegalStateException("lock timeout")).when(agentRunService).queueAfterDecision(ticketId, planId);

        listener.onPlanDecided(event);
        listener.onPlanDecided(new AgentPlanDecidedEvent(organizationId, ticketId, laterPlanId));

        verify(agentRunService).queueAfterDecision(ticketId, laterPlanId);
    }

    // The queue must never run for a decision that rolled back, and no request waits for it.
    @Test
    void onPlanDecided_runsAfterTheCommitOnTheRoutineExecutor() throws NoSuchMethodException {
        Method method = AgentPlanDecisionListener.class.getMethod("onPlanDecided", AgentPlanDecidedEvent.class);

        assertThat(method.getAnnotation(TransactionalEventListener.class).phase())
                .isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(method.getAnnotation(Async.class).value()).isEqualTo(RoutineConstant.EXECUTOR_BEAN_NAME);
    }
}
