package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;
import com.korur.oba.apps.kazan.ticket.helper.AgentTicketChangePublisher;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketAssignedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketUnassignedEvent;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class TicketAgentRoutineListenerUnitTest {

    private static final String TICKET_KEY = "KZN-311";
    private static final String TICKET_TITLE = "Export the invoices";
    private static final String TICKET_DESCRIPTION = "Every invoice of the month as one file.";

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private AgentTicketChangePublisher agentTicketChangePublisher;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private TicketAgentRoutineListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private Ticket ticket;

    @BeforeEach
    void setUp() {
        Board board = Board.builder().build();
        board.setId(boardId);
        ticket = Ticket.builder().key(TICKET_KEY).title(TICKET_TITLE).description(TICKET_DESCRIPTION)
                .status(TicketStatus.TODO).board(board).build();
        ticket.setId(ticketId);
        lenient().when(ticketQueryService.getEntityById(ticketId)).thenReturn(ticket);
    }

    /**
     * Every agent among the added assignees is published, in the order added, as one agent ticket assigned event with
     * the ticket's board, key, title and description, the TODO stage and the HUMAN actor kind, and the person among
     * them gets no event.
     */
    @Test
    void onTicketAssigneesAdded_everyAddedAgent_isPublishedInOrderWithTheTicketAndTheActorKind() {
        UUID agentId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();
        UUID otherAgentId = UUID.randomUUID();

        listener.onTicketAssigneesAdded(added(List.of(agentId, personId, otherAgentId),
                List.of(agentId, otherAgentId), UserKind.HUMAN));

        InOrder order = inOrder(applicationEventPublisher);
        order.verify(applicationEventPublisher).publishEvent(assigned(agentId, AgentTicketStage.TODO, UserKind.HUMAN));
        order.verify(applicationEventPublisher)
                .publishEvent(assigned(otherAgentId, AgentTicketStage.TODO, UserKind.HUMAN));
        order.verifyNoMoreInteractions();
    }

    // People are the usual assignees, so assigning only people must cost the ticket change nothing.
    /**
     * When only people are added, the listener neither reads the ticket nor publishes an event.
     */
    @Test
    void onTicketAssigneesAdded_onlyPeopleAdded_readsAndPublishesNothing() {
        listener.onTicketAssigneesAdded(added(List.of(UUID.randomUUID(), UUID.randomUUID()), List.of(),
                UserKind.HUMAN));

        verifyNoInteractions(ticketQueryService, applicationEventPublisher);
    }

    /**
     * An agent assigned by an agent is published with the AGENT actor kind.
     */
    @Test
    void onTicketAssigneesAdded_assignmentByAnAgent_publishesTheAgentKind() {
        UUID agentId = UUID.randomUUID();

        listener.onTicketAssigneesAdded(added(List.of(agentId), List.of(agentId), UserKind.AGENT));

        verify(applicationEventPublisher).publishEvent(assigned(agentId, AgentTicketStage.TODO, UserKind.AGENT));
    }

    /**
     * An agent added to a ticket in IN_PROGRESS is published with the IN_PROGRESS stage, not TODO, so agent work sees
     * that the ticket is no longer in TODO.
     */
    @Test
    void onTicketAssigneesAdded_ticketOutOfTodo_publishesItAsNotInTodo() {
        UUID agentId = UUID.randomUUID();
        ticket.setStatus(TicketStatus.IN_PROGRESS);

        listener.onTicketAssigneesAdded(added(List.of(agentId), List.of(agentId), UserKind.HUMAN));

        verify(applicationEventPublisher).publishEvent(assigned(agentId, AgentTicketStage.IN_PROGRESS, UserKind.HUMAN));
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
     * Removed assignees are published as one agent ticket unassigned event that lists every removed user, without
     * reading the ticket.
     */
    @Test
    void onTicketAssigneesRemoved_publishesEveryRemovedUser() {
        List<UUID> removed = List.of(UUID.randomUUID(), UUID.randomUUID());

        listener.onTicketAssigneesRemoved(new TicketAssigneesRemovedEvent(organizationId, ticketId, removed,
                UUID.randomUUID()));

        verify(applicationEventPublisher).publishEvent(new AgentTicketUnassignedEvent(organizationId, ticketId,
                removed));
        verifyNoInteractions(ticketQueryService);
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
        return new TicketAssigneesAddedEvent(organizationId, ticketId, TICKET_KEY, userIds, agentIds,
                UUID.randomUUID(), actorKind);
    }

    private AgentTicketAssignedEvent assigned(UUID assigneeUserId, AgentTicketStage stage, UserKind actorKind) {
        return new AgentTicketAssignedEvent(organizationId, boardId, ticketId, TICKET_KEY, TICKET_TITLE,
                TICKET_DESCRIPTION, stage, assigneeUserId, actorKind);
    }
}
