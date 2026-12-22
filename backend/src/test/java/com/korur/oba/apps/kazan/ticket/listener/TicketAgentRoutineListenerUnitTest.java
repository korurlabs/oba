package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;
import com.korur.oba.apps.kazan.ticket.helper.AgentTicketChangePublisher;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.event.AgentTicketAssignedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketUnassignedEvent;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class TicketAgentRoutineListenerUnitTest {

    private static final String TICKET_KEY = "KZN-311";
    private static final String TICKET_TITLE = "Renew the certificate";

    @Mock
    private AgentTicketChangePublisher agentTicketChangePublisher;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private TicketAgentRoutineListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();

    /**
     * Every agent among the added assignees is published, in the order added, as one agent ticket assigned event with
     * the ticket, the HUMAN actor kind and the person who made the change, and the person among them gets no event.
     * Agent work reads the ticket itself, so the event carries no ticket fields.
     */
    @Test
    void onTicketAssigneesAdded_everyAddedAgent_isPublishedInOrderWithTheTicketAndTheActorKind() {
        UUID agentId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();
        UUID otherAgentId = UUID.randomUUID();

        listener.onTicketAssigneesAdded(added(List.of(agentId, personId, otherAgentId),
                List.of(agentId, otherAgentId), UserKind.HUMAN));

        InOrder order = inOrder(applicationEventPublisher);
        order.verify(applicationEventPublisher).publishEvent(assigned(agentId, UserKind.HUMAN));
        order.verify(applicationEventPublisher).publishEvent(assigned(otherAgentId, UserKind.HUMAN));
        order.verifyNoMoreInteractions();
    }

    // People are the usual assignees, so assigning only people must cost the ticket change nothing.
    /**
     * When only people are added, the listener publishes no event.
     */
    @Test
    void onTicketAssigneesAdded_onlyPeopleAdded_publishesNothing() {
        listener.onTicketAssigneesAdded(added(List.of(UUID.randomUUID(), UUID.randomUUID()), List.of(),
                UserKind.HUMAN));

        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * An agent assigned by an agent is published with the AGENT actor kind.
     */
    @Test
    void onTicketAssigneesAdded_assignmentByAnAgent_publishesTheAgentKind() {
        UUID agentId = UUID.randomUUID();

        listener.onTicketAssigneesAdded(added(List.of(agentId), List.of(agentId), UserKind.AGENT));

        verify(applicationEventPublisher).publishEvent(assigned(agentId, UserKind.AGENT));
    }

    // Refused agent work must refuse the ticket change, so the refusal reaches the ticket service unchanged.
    /**
     * When publishing the agent ticket assigned event throws, the listener throws that same exception instead of
     * catching it.
     */
    @Test
    void onTicketAssigneesAdded_workRefused_throwsTheRefusal() {
        UUID agentId = UUID.randomUUID();
        IllegalStateException refusal = new IllegalStateException("refused");
        doThrow(refusal).when(applicationEventPublisher).publishEvent(any(AgentTicketAssignedEvent.class));

        assertThatThrownBy(() -> listener.onTicketAssigneesAdded(added(List.of(agentId), List.of(agentId),
                UserKind.HUMAN))).isSameAs(refusal);
    }

    /**
     * Removed assignees are published as one agent ticket unassigned event that lists every removed user.
     */
    @Test
    void onTicketAssigneesRemoved_publishesEveryRemovedUser() {
        List<UUID> removed = List.of(UUID.randomUUID(), UUID.randomUUID());

        listener.onTicketAssigneesRemoved(new TicketAssigneesRemovedEvent(organizationId, ticketId, removed,
                UUID.randomUUID()));

        verify(applicationEventPublisher).publishEvent(new AgentTicketUnassignedEvent(organizationId, ticketId,
                removed));
    }

    /**
     * A ticket moved to DONE is handed to the agent ticket change publisher as closed with DONE, and the listener
     * publishes no event of its own.
     */
    @Test
    void onTicketMovedToDone_publishesTheTicketAsClosedDone() {
        listener.onTicketMovedToDone(new TicketMovedToDoneEvent(organizationId, ticketId, UUID.randomUUID()));

        // The publisher writes the move before it publishes, so agent work's cancel takes the ticket row first.
        verify(agentTicketChangePublisher).publishClosed(organizationId, List.of(ticketId), AgentTicketClosure.DONE);
        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * Deleted tickets, a ticket and its sub-ticket, are handed to the agent ticket change publisher together as closed
     * with DELETED, and the listener publishes no event of its own.
     */
    @Test
    void onTicketsDeleted_publishesEveryDeletedTicketAsClosedDeleted() {
        UUID subTicketId = UUID.randomUUID();

        listener.onTicketsDeleted(new TicketsDeletedEvent(organizationId, List.of(ticketId, subTicketId),
                UUID.randomUUID()));

        verify(agentTicketChangePublisher).publishClosed(organizationId, List.of(ticketId, subTicketId),
                AgentTicketClosure.DELETED);
        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * Each of the four ticket handlers is a plain event listener, neither transactional nor async, so it
     * runs synchronously inside the ticket change's transaction: agent work and the ticket change commit
     * or roll back together.
     */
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

    private TicketAssigneesAddedEvent added(List<UUID> userIds, List<UUID> agentIds, UserKind actorKind) {
        return new TicketAssigneesAddedEvent(organizationId, ticketId, TICKET_KEY, TICKET_TITLE, userIds, agentIds,
                actorId, actorKind);
    }

    private AgentTicketAssignedEvent assigned(UUID assigneeUserId, UserKind actorKind) {
        return new AgentTicketAssignedEvent(organizationId, ticketId, assigneeUserId, actorKind, actorId);
    }
}
