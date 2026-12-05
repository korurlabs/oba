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
