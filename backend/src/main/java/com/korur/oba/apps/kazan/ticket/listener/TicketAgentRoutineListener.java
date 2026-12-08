package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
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

/**
 * Tells agent work how a ticket changes, so an agent starts and stops on the ticket while Kazan knows
 * nothing of agent runs: an added assignee, a removed assignee, a move to DONE and a delete are each
 * published again as an agent ticket event that names the ticket and the agents. Agent work reads the
 * ticket itself through {@link com.korur.oba.shrine.agent.service.AgentTicketReader}, which
 * {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketReader} answers in the same transaction.
 *
 * Each handler runs inside the transaction of the ticket change and publishes synchronously, and agent work
 * listens synchronously as well, so its work and the change commit or roll back together: refused work (an
 * open run already, or the ticket's plan runs of the day used) refuses the change, and a rolled-back change
 * starts nothing. The order of the ticket service's events is kept, so a removal ends the first agent's work
 * before an added agent's work starts.
 *
 * Only the agents among the added assignees are passed on, as the ticket change told them, so an assignment
 * of people, the usual one, publishes nothing. Agent work still decides whether an agent may start.
 * Every removed assignee is passed on without a lookup: agent work ignores the ones it does not know.
 */
@Component
@RequiredArgsConstructor
public class TicketAgentRoutineListener {

    private final AgentTicketChangePublisher agentTicketChangePublisher;
    private final ApplicationEventPublisher applicationEventPublisher;

    /**
     * Publishes one assignment for every added agent, in the order the change named them.
     *
     * @param event the assignment, before its commit
     */
    @EventListener
    public void onTicketAssigneesAdded(TicketAssigneesAddedEvent event) {
        // Tell agent work about each agent the change assigned, so it decides whether that agent starts on the ticket.
        publishTheAssignmentOfEachAgent(event);
    }

    /**
     * Publishes one assignment per added agent, with the kind and id of whoever made the change, so agent work
     * knows whom to tell when no run starts. Added people are not in the list and get no event.
     */
    private void publishTheAssignmentOfEachAgent(TicketAssigneesAddedEvent event) {
        // Publish the agents in the order the change named them, so their work starts in that order.
        for (UUID agentUserId : event.addedAgentUserIds()) {
            applicationEventPublisher.publishEvent(new AgentTicketAssignedEvent(event.organizationId(),
                    event.ticketId(), agentUserId, event.actorKind(), event.actorId()));
        }
    }

    /**
     * Publishes the removal of every removed assignee.
     *
     * @param event the removal, before its commit
     */
    @EventListener
    public void onTicketAssigneesRemoved(TicketAssigneesRemovedEvent event) {
        applicationEventPublisher.publishEvent(new AgentTicketUnassignedEvent(event.organizationId(),
                event.ticketId(), event.removedUserIds()));
    }

    /**
     * Publishes the ticket as closed: a person decided the work is done. The move is written first, so
     * agent work's cancel of the ticket's runs takes the ticket row before the run rows.
     *
     * @param event the move to DONE, before its commit
     */
    @EventListener
    public void onTicketMovedToDone(TicketMovedToDoneEvent event) {
        agentTicketChangePublisher.publishClosed(event.organizationId(), List.of(event.ticketId()),
                AgentTicketClosure.DONE);
    }

    /**
     * Publishes every deleted ticket, sub-tickets included, as closed. The delete is written first, so
     * agent work's cancel of the tickets' runs takes the ticket rows before the run rows.
     *
     * @param event the delete, before its commit
     */
    @EventListener
    public void onTicketsDeleted(TicketsDeletedEvent event) {
        agentTicketChangePublisher.publishClosed(event.organizationId(), event.ticketIds(),
                AgentTicketClosure.DELETED);
    }
}
