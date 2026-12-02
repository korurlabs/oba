package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketService;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.event.AgentTicketAssignedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketChangedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketClosedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketUnassignedEvent;

/**
 * Keeps Kaya's copy of an agent's ticket and starts and stops the agent's work on it as the ticket
 * changes: an agent a person assigns gets a PLAN run, and removing the agent, moving the ticket to DONE or
 * deleting it cancels the agent's open run. Each handler writes the copy first, so the run service reads
 * the ticket as the change left it.
 *
 * Each handler runs synchronously inside the transaction of the ticket change, so the run and the change
 * commit or roll back together: a refused run (an open run already, or the ticket's plan runs of the day
 * used) is thrown back to the ticket change, which it refuses, and a rolled-back change queues nothing. The
 * routine is fired only after the commit, by {@link AgentRunFireListener}.
 *
 * The ticket app names every added agent and every removed assignee; {@link AgentRunService#enqueuePlan}
 * skips a person, an agent that cannot be started and a change an agent made.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketListener {

    private final AgentRunService agentRunService;
    private final AgentTicketService agentTicketService;

    /**
     * Records the ticket's new title, description, stage, board or key in its copy.
     *
     * @param event the change, before its commit
     */
    @EventListener
    public void onAgentTicketChanged(AgentTicketChangedEvent event) {
        agentTicketService.recordTicket(event.organizationId(), event.boardId(), event.ticketId(), event.key(),
                event.title(), event.description(), event.stage());
    }

    /**
     * Records an agent among the added assignees with the ticket, and queues a PLAN run when it is an agent
     * that may start.
     *
     * @param event the assignment, before its commit
     */
    @EventListener
    public void onAgentTicketAssigned(AgentTicketAssignedEvent event) {
        agentTicketService.recordAssigned(event.organizationId(), event.boardId(), event.ticketId(),
                event.ticketKey(), event.ticketTitle(), event.ticketDescription(), event.ticketStage(),
                event.assigneeUserId());
        agentRunService.enqueuePlan(event.organizationId(), event.ticketId(), event.assigneeUserId(),
                event.actorKind());
    }

    /**
     * Removes the removed agents from the ticket's copy and cancels the open run of every one of them.
     *
     * @param event the removal, before its commit
     */
    @EventListener
    public void onAgentTicketUnassigned(AgentTicketUnassignedEvent event) {
        agentTicketService.recordUnassigned(event.ticketId(), event.removedUserIds());
        agentRunService.cancelOpenRunsOf(event.organizationId(), event.ticketId(), event.removedUserIds(),
                AgentRunConstant.REASON_AGENT_UNASSIGNED);
    }

    /**
     * Records every closed ticket as DONE or deleted in its copy and cancels its open run, sub-tickets of a
     * deleted ticket included.
     *
     * @param event the move to DONE or the delete, before its commit
     */
    @EventListener
    public void onAgentTicketClosed(AgentTicketClosedEvent event) {
        agentTicketService.recordClosed(event.ticketIds(), event.closure());
        String reason = event.closure() == AgentTicketClosure.DONE
                ? AgentRunConstant.REASON_TICKET_DONE
                : AgentRunConstant.REASON_TICKET_DELETED;
        for (UUID ticketId : event.ticketIds()) {
            agentRunService.cancelOpenRuns(event.organizationId(), ticketId, reason);
        }
    }
}
