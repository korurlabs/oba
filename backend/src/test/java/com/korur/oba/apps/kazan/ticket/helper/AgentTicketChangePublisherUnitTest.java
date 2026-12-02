package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketChangedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketClosedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class AgentTicketChangePublisherUnitTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private AgentTicketChangePublisher publisher;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private Ticket ticket;

    @BeforeEach
    void setUp() {
        Board board = Board.builder().organizationId(organizationId).build();
        board.setId(boardId);
        ticket = Ticket.builder().key("KZN-311").title("Export the invoices").description("As CSV")
                .status(TicketStatus.IN_REVIEW).board(board).build();
        ticket.setId(ticketId);
    }

    // The ticket's change holds its row before the copy is written, the order every agent work path takes,
    // so two writers never wait on each other's rows.
    /**
     * A ticket assigned to a person and an agent is flushed to its row first and then published as it is now: its
     * organization, board, key, title, description and IN_REVIEW stage.
     */
    @Test
    void publishIfAgentAssigned_agentAmongAssignees_writesTheTicketThenPublishesItAsItIsNow() {
        assign(UserKind.HUMAN);
        assign(UserKind.AGENT);

        publisher.publishIfAgentAssigned(ticket);

        InOrder order = inOrder(ticketRepository, applicationEventPublisher);
        order.verify(ticketRepository).flush();
        order.verify(applicationEventPublisher).publishEvent(new AgentTicketChangedEvent(organizationId, boardId,
                ticketId, "KZN-311", "Export the invoices", "As CSV", AgentTicketStage.IN_REVIEW));
    }

    /**
     * A ticket assigned only to a person writes and publishes nothing, because agent work keeps no copy of it.
     */
    @Test
    void publishIfAgentAssigned_onlyPeopleAssigned_publishesNothing() {
        assign(UserKind.HUMAN);

        publisher.publishIfAgentAssigned(ticket);

        verifyNoInteractions(ticketRepository, applicationEventPublisher);
    }

    /**
     * An agent's ticket that is not stored yet (it has no id) writes and publishes nothing, because its assignment
     * event carries it.
     */
    @Test
    void publishIfAgentAssigned_ticketNotStoredYet_publishesNothing() {
        assign(UserKind.AGENT);
        ticket.setId(null);

        publisher.publishIfAgentAssigned(ticket);

        verifyNoInteractions(ticketRepository);
        verifyNoInteractions(applicationEventPublisher);
    }

    // A restored ticket is read again after the restore, so the event carries the assignees that came back.
    /**
     * Of two restored tickets, only the one assigned to an agent is published; the one assigned only to a person is
     * not.
     */
    @Test
    void publishRestored_agentsTicketAmongRestored_publishesOnlyIt() {
        assign(UserKind.AGENT);
        Ticket peoplesTicket = ticketOn(ticket.getBoard());
        assign(peoplesTicket, UserKind.HUMAN);
        when(ticketRepository.findAllById(List.of(ticketId, peoplesTicket.getId())))
                .thenReturn(List.of(ticket, peoplesTicket));

        publisher.publishRestored(List.of(ticketId, peoplesTicket.getId()));

        verify(applicationEventPublisher).publishEvent(new AgentTicketChangedEvent(organizationId, boardId,
                ticketId, "KZN-311", "Export the invoices", "As CSV", AgentTicketStage.IN_REVIEW));
        verifyNoMoreInteractions(applicationEventPublisher);
    }

    /**
     * An empty list of restored tickets reads no ticket and publishes nothing.
     */
    @Test
    void publishRestored_nothingRestored_readsAndPublishesNothing() {
        publisher.publishRestored(List.of());

        verifyNoInteractions(ticketRepository, applicationEventPublisher);
    }

    // Agent work cancels the closed tickets' runs, which locks each ticket row first. The close is written
    // before, so it holds the ticket rows ahead of the run rows, the order of a run call on the same ticket.
    /**
     * Closing two tickets as DELETED flushes the change to their rows first and then publishes one closed event with
     * both tickets.
     */
    @Test
    void publishClosed_closedTickets_writesTheCloseThenPublishesIt() {
        List<UUID> ticketIds = List.of(ticketId, UUID.randomUUID());

        publisher.publishClosed(organizationId, ticketIds, AgentTicketClosure.DELETED);

        InOrder order = inOrder(ticketRepository, applicationEventPublisher);
        order.verify(ticketRepository).flush();
        order.verify(applicationEventPublisher).publishEvent(new AgentTicketClosedEvent(organizationId, ticketIds,
                AgentTicketClosure.DELETED));
    }

    /**
     * Closing an empty list of tickets flushes nothing and publishes nothing.
     */
    @Test
    void publishClosed_noTickets_writesAndPublishesNothing() {
        publisher.publishClosed(organizationId, List.of(), AgentTicketClosure.DONE);

        verifyNoInteractions(ticketRepository, applicationEventPublisher);
    }

    // A bulk delete takes the sub-tickets with it, so they are collected from the tree before the delete.
    /**
     * An agent's ticket, its sub-ticket assigned to a person and that sub-ticket's own sub-ticket assigned to an agent
     * yield the two agents' tickets under their organization. The deepest ticket, passed again on its own, is listed
     * once, and nothing is read from the repository or published.
     */
    @Test
    void agentTicketIdsByOrganization_subTicketsAtEveryDepth_listsEachAgentsTicketOnce() {
        Ticket child = ticketOn(ticket.getBoard());
        Ticket grandChild = ticketOn(ticket.getBoard());
        ticket.getSubTickets().add(child);
        child.getSubTickets().add(grandChild);
        assign(UserKind.AGENT);
        assign(child, UserKind.HUMAN);
        assign(grandChild, UserKind.AGENT);

        Map<UUID, List<UUID>> found = publisher.agentTicketIdsByOrganization(List.of(ticket, grandChild));

        assertThat(found).containsExactly(Map.entry(organizationId, List.of(ticketId, grandChild.getId())));
        verifyNoInteractions(ticketRepository, applicationEventPublisher);
    }

    /**
     * Deleted tickets of two organizations are published as one DELETED closed event per organization, each with that
     * organization's tickets.
     */
    @Test
    void publishDeleted_ticketsOfTwoOrganizations_publishesOneClosedEventEach() {
        UUID otherOrganizationId = UUID.randomUUID();
        List<UUID> ours = List.of(ticketId);
        List<UUID> theirs = List.of(UUID.randomUUID(), UUID.randomUUID());
        Map<UUID, List<UUID>> deleted = new LinkedHashMap<>();
        deleted.put(organizationId, ours);
        deleted.put(otherOrganizationId, theirs);

        publisher.publishDeleted(deleted);

        verify(applicationEventPublisher).publishEvent(new AgentTicketClosedEvent(organizationId, ours,
                AgentTicketClosure.DELETED));
        verify(applicationEventPublisher).publishEvent(new AgentTicketClosedEvent(otherOrganizationId, theirs,
                AgentTicketClosure.DELETED));
    }

    private Ticket ticketOn(Board board) {
        Ticket other = Ticket.builder().key("KZN-" + UUID.randomUUID()).title("Other").status(TicketStatus.TODO)
                .board(board).build();
        other.setId(UUID.randomUUID());
        return other;
    }

    private void assign(UserKind kind) {
        assign(ticket, kind);
    }

    private static void assign(Ticket target, UserKind kind) {
        User user = User.builder().id(UUID.randomUUID()).kind(kind).build();
        target.getAssignees().add(TicketAssignee.builder().user(user).ticket(target).build());
    }
}
