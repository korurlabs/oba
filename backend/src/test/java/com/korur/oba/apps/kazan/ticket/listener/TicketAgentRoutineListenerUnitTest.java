package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class TicketAgentRoutineListenerUnitTest {

    private static final String TICKET_KEY = "KZN-311";

    @Mock
    private AgentRunService agentRunService;

    @InjectMocks
    private TicketAgentRoutineListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @Test
    void onTicketAssigneesAdded_everyAddedUser_isPassedToEnqueueWithTheActorKind() {
        UUID agentId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();

        listener.onTicketAssigneesAdded(added(List.of(agentId, personId), UserKind.HUMAN));

        InOrder order = inOrder(agentRunService);
        order.verify(agentRunService).enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN);
        order.verify(agentRunService).enqueuePlan(organizationId, ticketId, personId, UserKind.HUMAN);
    }

    @Test
    void onTicketAssigneesAdded_assignmentByAnAgent_passesTheAgentKindSoNothingIsQueued() {
        UUID agentId = UUID.randomUUID();

        listener.onTicketAssigneesAdded(added(List.of(agentId), UserKind.AGENT));

        verify(agentRunService).enqueuePlan(organizationId, ticketId, agentId, UserKind.AGENT);
    }

    // A refused run must refuse the ticket change, so the refusal reaches the ticket service unchanged.
    @Test
    void onTicketAssigneesAdded_runRefused_throwsTheRefusal() {
        UUID agentId = UUID.randomUUID();
        ConflictException refusal = new ConflictException(ExceptionDomainKayaError.AGW_RUN_OPEN,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
        when(agentRunService.enqueuePlan(organizationId, ticketId, agentId, UserKind.HUMAN)).thenThrow(refusal);

        assertThatThrownBy(() -> listener.onTicketAssigneesAdded(added(List.of(agentId), UserKind.HUMAN)))
                .isSameAs(refusal);
    }

    @Test
    void onTicketAssigneesRemoved_cancelsTheRemovedUsersRunsAsUnassigned() {
        List<UUID> removed = List.of(UUID.randomUUID(), UUID.randomUUID());

        listener.onTicketAssigneesRemoved(new TicketAssigneesRemovedEvent(organizationId, ticketId, removed,
                UUID.randomUUID()));

        verify(agentRunService).cancelOpenRunsOf(ticketId, removed, AgentRunConstant.REASON_AGENT_UNASSIGNED);
    }

    @Test
    void onTicketMovedToDone_cancelsTheTicketsOpenRun() {
        listener.onTicketMovedToDone(new TicketMovedToDoneEvent(organizationId, ticketId, UUID.randomUUID()));

        verify(agentRunService).cancelOpenRuns(ticketId, AgentRunConstant.REASON_TICKET_DONE);
    }

    @Test
    void onTicketsDeleted_cancelsTheOpenRunOfEveryDeletedTicket() {
        UUID subTicketId = UUID.randomUUID();

        listener.onTicketsDeleted(new TicketsDeletedEvent(organizationId, List.of(ticketId, subTicketId),
                UUID.randomUUID()));

        verify(agentRunService).cancelOpenRuns(ticketId, AgentRunConstant.REASON_TICKET_DELETED);
        verify(agentRunService).cancelOpenRuns(subTicketId, AgentRunConstant.REASON_TICKET_DELETED);
    }

    // The run and the ticket change commit or roll back together, which only a listener that runs
    // synchronously inside the change's transaction gives.
    @Test
    void handlers_runSynchronouslyInsideTheTicketTransaction() throws NoSuchMethodException {
        for (Method method : List.of(
                TicketAgentRoutineListener.class.getMethod("onTicketAssigneesAdded", TicketAssigneesAddedEvent.class),
                TicketAgentRoutineListener.class.getMethod("onTicketAssigneesRemoved", TicketAssigneesRemovedEvent.class),
                TicketAgentRoutineListener.class.getMethod("onTicketMovedToDone", TicketMovedToDoneEvent.class),
                TicketAgentRoutineListener.class.getMethod("onTicketsDeleted", TicketsDeletedEvent.class))) {
            assertThat(method.getAnnotation(EventListener.class)).as(method.getName()).isNotNull();
            assertThat(method.getAnnotation(TransactionalEventListener.class)).as(method.getName()).isNull();
            assertThat(method.getAnnotation(Async.class)).as(method.getName()).isNull();
        }
    }

    private TicketAssigneesAddedEvent added(List<UUID> userIds, UserKind actorKind) {
        return new TicketAssigneesAddedEvent(organizationId, ticketId, TICKET_KEY, userIds, UUID.randomUUID(),
                actorKind);
    }
}
