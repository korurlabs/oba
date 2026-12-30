package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.event.AgentTicketAssignedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketClosedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketUnassignedEvent;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class AgentTicketListenerUnitTest {

    @Mock
    private AgentRunService agentRunService;

    @InjectMocks
    private AgentTicketListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();

    /**
     * An assignment made by a person passes the assigned user, the HUMAN actor kind and the person who made the
     * assignment on, to queue the PLAN run.
     */
    @Test
    void onAgentTicketAssigned_passesTheAssigneeAndTheActorKindToQueuePlanRun() {
        UUID agentId = UUID.randomUUID();

        listener.onAgentTicketAssigned(assigned(agentId, UserKind.HUMAN));

        verify(agentRunService).queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, actorId);
    }

    /**
     * An assignment made by an agent passes the AGENT actor kind on, to queue the PLAN run, which queues nothing for a
     * change an agent made.
     */
    @Test
    void onAgentTicketAssigned_assignmentByAnAgent_passesTheAgentKindSoNothingIsQueued() {
        UUID agentId = UUID.randomUUID();

        listener.onAgentTicketAssigned(assigned(agentId, UserKind.AGENT));

        verify(agentRunService).queuePlanRun(organizationId, ticketId, agentId, UserKind.AGENT, actorId);
    }

    // A refused run must refuse the ticket change, so the refusal reaches the ticket service unchanged.
    /**
     * When the run service refuses the PLAN run because the ticket already has an open run, the listener throws that
     * same refusal, so the ticket change that assigned the agent is refused too.
     */
    @Test
    void onAgentTicketAssigned_runRefused_throwsTheRefusal() {
        UUID agentId = UUID.randomUUID();
        ConflictException refusal = new ConflictException(ExceptionDomainSkillsError.AGW_RUN_OPEN,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
        when(agentRunService.queuePlanRun(organizationId, ticketId, agentId, UserKind.HUMAN, actorId))
                .thenThrow(refusal);

        assertThatThrownBy(() -> listener.onAgentTicketAssigned(assigned(agentId, UserKind.HUMAN)))
                .isSameAs(refusal);
    }

    /**
     * Removing assignees cancels the open runs of exactly those users on the ticket with the reason
     * AGENT_UNASSIGNED.
     */
    @Test
    void onAgentTicketUnassigned_cancelsTheRemovedUsersRunsAsUnassigned() {
        List<UUID> removed = List.of(UUID.randomUUID(), UUID.randomUUID());

        listener.onAgentTicketUnassigned(new AgentTicketUnassignedEvent(organizationId, ticketId, removed));

        verify(agentRunService).cancelOpenRunsOf(organizationId, ticketId, removed, AgentRunConstant.REASON_AGENT_UNASSIGNED);
    }

    /**
     * Moving a ticket to DONE cancels the ticket's open run with the reason TICKET_DONE.
     */
    @Test
    void onAgentTicketClosed_done_cancelsTheTicketsOpenRun() {
        listener.onAgentTicketClosed(new AgentTicketClosedEvent(organizationId, List.of(ticketId),
                AgentTicketClosure.DONE));

        verify(agentRunService).cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DONE);
    }

    /**
     * Deleting a ticket together with its sub-ticket cancels the open run of each of them with the reason
     * TICKET_DELETED.
     */
    @Test
    void onAgentTicketClosed_deleted_cancelsTheOpenRunOfEveryDeletedTicket() {
        UUID subTicketId = UUID.randomUUID();

        listener.onAgentTicketClosed(new AgentTicketClosedEvent(organizationId, List.of(ticketId, subTicketId),
                AgentTicketClosure.DELETED));

        verify(agentRunService).cancelOpenRuns(organizationId, ticketId, AgentRunConstant.REASON_TICKET_DELETED);
        verify(agentRunService).cancelOpenRuns(organizationId, subTicketId, AgentRunConstant.REASON_TICKET_DELETED);
    }

    // The run and the ticket change commit or roll back together, which only a listener that runs
    // synchronously inside the change's transaction gives.
    /**
     * Every handler of the listener is a plain event listener, neither a transactional event listener nor asynchronous,
     * so it runs synchronously inside the transaction of the ticket change.
     */
    @Test
    void handlers_runSynchronouslyInsideTheTicketTransaction() throws NoSuchMethodException {
        for (Method method : List.of(
                AgentTicketListener.class.getMethod("onAgentTicketAssigned", AgentTicketAssignedEvent.class),
                AgentTicketListener.class.getMethod("onAgentTicketUnassigned", AgentTicketUnassignedEvent.class),
                AgentTicketListener.class.getMethod("onAgentTicketClosed", AgentTicketClosedEvent.class))) {
            assertThat(method.getAnnotation(EventListener.class)).as(method.getName()).isNotNull();
            assertThat(method.getAnnotation(TransactionalEventListener.class)).as(method.getName()).isNull();
            assertThat(method.getAnnotation(Async.class)).as(method.getName()).isNull();
        }
    }

    private AgentTicketAssignedEvent assigned(UUID assigneeUserId, UserKind actorKind) {
        return new AgentTicketAssignedEvent(organizationId, ticketId, assigneeUserId, actorKind, actorId);
    }
}
