package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunService;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;

/**
 * Starts and stops an agent's work on a ticket as the ticket changes: an agent a person assigns gets a
 * PLAN run, and removing the agent, moving the ticket to DONE or deleting it cancels the agent's open run.
 *
 * Each handler runs inside the transaction of the ticket change, so the run and the change commit or roll
 * back together: a refused run (an open run already, or the ticket's plan runs of the day used) refuses the
 * change, and a rolled-back change queues nothing. The routine is fired only after the commit, by
 * {@link com.korur.oba.apps.kazan.agentrun.listener.AgentRunFireListener}.
 *
 * It lives in Kazan, which owns the ticket and the run, so the agent and connector code stays free of
 * tickets. {@link AgentRunService#enqueuePlan} skips a person, an agent that cannot be started and a change
 * an agent made, so every added assignee is passed on without a lookup here.
 */
@Component
@RequiredArgsConstructor
public class TicketAgentRoutineListener {

    private final AgentRunService agentRunService;

    /**
     * Queues a PLAN run for every agent among the added assignees.
     *
     * @param event the assignment, before its commit
     */
    @EventListener
    public void onTicketAssigneesAdded(TicketAssigneesAddedEvent event) {
        for (UUID userId : event.addedUserIds()) {
            agentRunService.enqueuePlan(event.organizationId(), event.ticketId(), userId, event.actorKind());
        }
    }

    /**
     * Cancels the open run of every agent among the removed assignees.
     *
     * @param event the removal, before its commit
     */
    @EventListener
    public void onTicketAssigneesRemoved(TicketAssigneesRemovedEvent event) {
        agentRunService.cancelOpenRunsOf(event.ticketId(), event.removedUserIds(),
                AgentRunConstant.REASON_AGENT_UNASSIGNED);
    }

    /**
     * Cancels the ticket's open run: a person decided the work is done.
     *
     * @param event the move to DONE, before its commit
     */
    @EventListener
    public void onTicketMovedToDone(TicketMovedToDoneEvent event) {
        agentRunService.cancelOpenRuns(event.ticketId(), AgentRunConstant.REASON_TICKET_DONE);
    }

    /**
     * Cancels the open run of every deleted ticket, sub-tickets included.
     *
     * @param event the delete, before its commit
     */
    @EventListener
    public void onTicketsDeleted(TicketsDeletedEvent event) {
        for (UUID ticketId : event.ticketIds()) {
            agentRunService.cancelOpenRuns(ticketId, AgentRunConstant.REASON_TICKET_DELETED);
        }
    }
}
