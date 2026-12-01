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

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketChangedEvent;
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

    @Test
    void publishIfAgentAssigned_onlyPeopleAssigned_publishesNothing() {
        assign(UserKind.HUMAN);

        publisher.publishIfAgentAssigned(ticket);

        verifyNoInteractions(ticketRepository, applicationEventPublisher);
    }

    @Test
    void publishIfAgentAssigned_ticketNotStoredYet_publishesNothing() {
        assign(UserKind.AGENT);
        ticket.setId(null);

        publisher.publishIfAgentAssigned(ticket);

        verifyNoInteractions(ticketRepository);
        verifyNoInteractions(applicationEventPublisher);
    }

    private void assign(UserKind kind) {
        User user = User.builder().id(UUID.randomUUID()).kind(kind).build();
        ticket.getAssignees().add(TicketAssignee.builder().user(user).ticket(ticket).build());
    }
}
