package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.shrine.agent.event.AgentTicketChangedEvent;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Tells agent work that a ticket one of its agents is assigned to changed its title, description, status,
 * board or key, so agent work keeps its own copy of the ticket current without reading Kazan. A ticket
 * without an agent among its assignees publishes nothing: agent work keeps no copy of it.
 *
 * The ticket's change is written to its row before the event is published. Agent work locks the ticket row
 * before it changes its runs or moves the ticket, so the change holds the ticket row before the copy is
 * written, the same order, and a person's change and an agent's call on one ticket never wait on each other
 * in a circle. Locking the row a second time here instead would wait for any other change that already
 * refers to the ticket, which may itself wait for this one.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketChangePublisher {

    private final TicketRepository ticketRepository;
    private final ApplicationEventPublisher applicationEventPublisher;

    /**
     * Publishes the ticket as it is now when an agent is among its assignees. Runs inside the caller's
     * transaction; a ticket that is not stored yet publishes nothing, its assignment event carries it.
     *
     * @param ticket the changed ticket
     */
    public void publishIfAgentAssigned(Ticket ticket) {
        if (ticket.getId() == null || !hasAgentAssignee(ticket)) {
            return;
        }
        ticketRepository.flush();
        applicationEventPublisher.publishEvent(new AgentTicketChangedEvent(ticket.getBoard().getOrganizationId(),
                ticket.getBoard().getId(), ticket.getId(), ticket.getKey(), ticket.getTitle(),
                ticket.getDescription(), AgentTicketStageMapper.toStage(ticket.getStatus())));
    }

    private static boolean hasAgentAssignee(Ticket ticket) {
        for (TicketAssignee assignee : ticket.getAssignees()) {
            if (assignee.getUser() != null && assignee.getUser().getKind() == UserKind.AGENT) {
                return true;
            }
        }
        return false;
    }
}
