package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.event.AgentTicketAssignedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketClosedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketUnassignedEvent;

/**
 * Starts and stops an agent's work on a ticket as the ticket changes: an agent a person assigns gets a PLAN
 * run, and removing the agent, moving the ticket to DONE or deleting it cancels the agent's open run. The
 * ticket app publishes the events after it wrote the change, and the run service reads the ticket through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader} in the same transaction, so it sees the
 * ticket as the change left it.
 *
 * Each handler runs synchronously inside the transaction of the ticket change, so the run and the change
 * commit or roll back together: a refused run (an open run already, or the ticket's plan runs of the day
 * used) is thrown back to the ticket change, which it refuses, and a rolled-back change queues nothing. The
 * routine is fired only after the commit, by {@link AgentRunFireListener}.
 *
 * The ticket app names every added agent and every removed assignee; {@link AgentRunService#queuePlanRun}
 * skips a person, an agent that cannot be started and a change an agent made.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketListener {

    private final AgentRunService agentRunService;

    /**
     * Queues a PLAN run for an agent among the added assignees when it is an agent that may start.
     *
     * @param event the assignment, before its commit
     */
    @EventListener
    public void onAgentTicketAssigned(AgentTicketAssignedEvent event) {
        agentRunService.queuePlanRun(event.organizationId(), event.ticketId(), event.assigneeUserId(),
                event.actorKind(), event.actorId());
    }

    /**
     * Cancels the open run of every removed agent.
     *
     * @param event the removal, before its commit
     */
    @EventListener
    public void onAgentTicketUnassigned(AgentTicketUnassignedEvent event) {
        agentRunService.cancelOpenRunsOf(event.organizationId(), event.ticketId(), event.removedUserIds(),
                AgentRunConstant.REASON_AGENT_UNASSIGNED);
    }

    /**
     * Cancels the open run of every closed ticket, sub-tickets of a deleted ticket included.
     *
     * @param event the move to DONE or the delete, before its commit
     */
    @EventListener
    public void onAgentTicketClosed(AgentTicketClosedEvent event) {
        String reason = event.closure() == AgentTicketClosure.DONE
                ? AgentRunConstant.REASON_TICKET_DONE
                : AgentRunConstant.REASON_TICKET_DELETED;
        for (UUID ticketId : event.ticketIds()) {
            agentRunService.cancelOpenRuns(event.organizationId(), ticketId, reason);
        }
    }
}
