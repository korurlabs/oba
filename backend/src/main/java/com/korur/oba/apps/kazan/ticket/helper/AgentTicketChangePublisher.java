package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.event.AgentTicketChangedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketClosedEvent;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Tells agent work that a ticket one of its agents is assigned to changed its title, description, status,
 * board or key, came back from a delete, or was closed, so agent work keeps its own copy of the ticket
 * current without reading Kazan. A ticket without an agent among its assignees publishes nothing: agent work
 * keeps no copy of it.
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

    /**
     * Publishes every restored ticket that has an agent among its assignees, so agent work serves the ticket
     * again. The tickets are read after the restore, so their assignees are the restored ones.
     *
     * @param restoredTicketIds the tickets that came back from a delete, sub-tickets included
     */
    public void publishRestored(Collection<UUID> restoredTicketIds) {
        if (restoredTicketIds.isEmpty()) {
            return;
        }
        for (Ticket ticket : ticketRepository.findAllById(restoredTicketIds)) {
            publishIfAgentAssigned(ticket);
        }
    }

    /**
     * Publishes tickets as closed after their change is written to their rows. Agent work then cancels the
     * tickets' open runs, which locks each ticket row first; with the change still unwritten, the change
     * would take the ticket rows only after the run rows, the reverse of a run call on the same ticket, and
     * the two could wait on each other.
     *
     * @param organizationId organization of the tickets
     * @param ticketIds      the closed tickets; nothing is published when empty
     * @param closure        whether a person finished the work or the tickets were deleted
     */
    public void publishClosed(UUID organizationId, List<UUID> ticketIds, AgentTicketClosure closure) {
        if (ticketIds.isEmpty()) {
            return;
        }
        ticketRepository.flush();
        applicationEventPublisher.publishEvent(new AgentTicketClosedEvent(organizationId, ticketIds, closure));
    }

    /**
     * The given tickets and their sub-tickets at every depth that have an agent among their assignees, by
     * organization. Read before a delete, which takes the sub-tickets and the assignees with it.
     *
     * @param tickets the tickets about to be deleted
     * @return the agents' tickets among them and their sub-tickets, each listed once, by organization
     */
    public Map<UUID, List<UUID>> agentTicketIdsByOrganization(List<Ticket> tickets) {
        Map<UUID, List<UUID>> ticketIdsByOrganization = new LinkedHashMap<>();
        Set<UUID> seen = new HashSet<>();
        Deque<Ticket> pending = new ArrayDeque<>(tickets);
        while (!pending.isEmpty()) {
            Ticket ticket = pending.removeFirst();
            if (ticket.getId() == null || !seen.add(ticket.getId())) {
                continue;
            }
            if (hasAgentAssignee(ticket)) {
                ticketIdsByOrganization.computeIfAbsent(ticket.getBoard().getOrganizationId(),
                        (UUID organizationId) -> new ArrayList<>()).add(ticket.getId());
            }
            pending.addAll(ticket.getSubTickets());
        }
        return ticketIdsByOrganization;
    }

    /**
     * Publishes deleted tickets as closed, one event per organization.
     *
     * @param ticketIdsByOrganization the deleted agents' tickets, as read before the delete
     */
    public void publishDeleted(Map<UUID, List<UUID>> ticketIdsByOrganization) {
        for (Map.Entry<UUID, List<UUID>> entry : ticketIdsByOrganization.entrySet()) {
            publishClosed(entry.getKey(), entry.getValue(), AgentTicketClosure.DELETED);
        }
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
