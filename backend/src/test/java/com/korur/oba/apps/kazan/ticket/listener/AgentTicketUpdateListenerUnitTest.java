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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentTicketUpdateListenerUnitTest {

    private static final String COMMENT = "The BUILD run failed: tests are red. Session: none";
    private static final Set<AgentTicketStage> FROM_STAGES = Set.of(AgentTicketStage.IN_PROGRESS,
            AgentTicketStage.IN_REVIEW);

    @Mock
    private TicketService ticketService;

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private CommentService commentService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentTicketUpdateListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();

    /**
     * An update with a target stage and a comment first moves the ticket from IN_PROGRESS or IN_REVIEW to TODO for the
     * agent's run, then writes the comment with the agent as its author.
     */
    @Test
    void onAgentTicketUpdateRequested_moveAndComment_movesTheTicketThenCommentsInTheAgentsName() {
        Ticket ticket = liveTicket();
        User agent = liveAgent();

        listener.onAgentTicketUpdateRequested(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, COMMENT, AgentTicketStage.TODO, FROM_STAGES));

        InOrder order = inOrder(ticketService, commentService);
        order.verify(ticketService).moveForAgentRun(ticketId, agentUserId, FROM_STAGES, AgentTicketStage.TODO);
        order.verify(commentService).createAgentComment(agent, ticket, COMMENT);
    }

    /**
     * An update without a target stage writes the agent's comment on the ticket and moves nothing.
     */
    @Test
    void onAgentTicketUpdateRequested_commentAlone_writesOnlyTheComment() {
        Ticket ticket = liveTicket();
        User agent = liveAgent();

        listener.onAgentTicketUpdateRequested(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, COMMENT, null, Set.of()));

        verify(commentService).createAgentComment(agent, ticket, COMMENT);
        verifyNoInteractions(ticketService);
    }

    /**
     * An update without a comment moves the ticket to IN_PROGRESS and reads neither the ticket nor the agent, since
     * nothing is written in the agent's name.
     */
    @Test
    void onAgentTicketUpdateRequested_moveAlone_movesWithoutReadingTheTicketOrTheAgent() {
        listener.onAgentTicketUpdateRequested(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, null, AgentTicketStage.IN_PROGRESS, FROM_STAGES));

        verify(ticketService).moveForAgentRun(ticketId, agentUserId, FROM_STAGES, AgentTicketStage.IN_PROGRESS);
        verifyNoInteractions(ticketQueryService, userQueryService, commentService);
    }

    /**
     * When the ticket is no longer found, a comment update writes no comment and does not look up the agent.
     */
    @Test
    void onAgentTicketUpdateRequested_ticketDeletedMeanwhile_writesNoComment() {
        when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.empty());

        listener.onAgentTicketUpdateRequested(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, COMMENT, null, Set.of()));

        verify(commentService, never()).createAgentComment(any(), any(), any());
        verifyNoInteractions(userQueryService);
    }

    // A comment needs an author, so an agent that left the organization still has its ticket moved back but
    // writes nothing on it.
    /**
     * When the agent is no longer found in the organization, the ticket is still moved back to TODO and no comment is
     * written.
     */
    @Test
    void onAgentTicketUpdateRequested_agentLeftTheOrganization_movesButWritesNoComment() {
        liveTicket();
        when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

        listener.onAgentTicketUpdateRequested(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, COMMENT, AgentTicketStage.TODO, FROM_STAGES));

        verify(ticketService).moveForAgentRun(ticketId, agentUserId, FROM_STAGES, AgentTicketStage.TODO);
        verify(commentService, never()).createAgentComment(any(), any(), any());
    }

    // The report and the run change commit or roll back together, which only a listener that runs
    // synchronously inside the run change's transaction gives.
    /**
     * The listener method carries a plain event listener annotation and neither a transactional event listener
     * annotation nor an async one.
     */
    @Test
    void onAgentTicketUpdateRequested_runsSynchronouslyInsideTheRunChangeTransaction() throws NoSuchMethodException {
        Method method = AgentTicketUpdateListener.class.getMethod("onAgentTicketUpdateRequested",
                AgentTicketUpdateRequestedEvent.class);

        assertThat(method.getAnnotation(EventListener.class)).isNotNull();
        assertThat(method.getAnnotation(TransactionalEventListener.class)).isNull();
        assertThat(method.getAnnotation(Async.class)).isNull();
    }

    private Ticket liveTicket() {
        Ticket ticket = Ticket.builder().key("KZN-7").title("Export the invoices").build();
        ticket.setId(ticketId);
        when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private User liveAgent() {
        User agent = User.builder().id(agentUserId).kind(UserKind.AGENT).build();
        when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.of(agent));
        return agent;
    }
}
