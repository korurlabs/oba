package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.dto.projection.AgentTicketProjection;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Kazan's answer to the ticket reads of agent work: the implementation of {@link AgentTicketReader}, the one
 * bean agent work calls to read the tickets its agents run on.
 *
 * The tickets are read from Kazan's own rows each time, with native queries that see the rows as they are
 * now, so agent work never acts on ticket data that fell behind, and every read is limited to the
 * organization of the ticket's board. The status is passed on as the stage of the same name through
 * {@link AgentTicketStageMapper}, so Kazan's ticket entity never leaves this app.
 */
@Component
@RequiredArgsConstructor
public class KazanAgentTicketReader implements AgentTicketReader {

    private final TicketRepository ticketRepository;
    private final TicketAssigneeRepository ticketAssigneeRepository;

    /**
     * Runs in the caller's read-write transaction, so the lock holds until the caller commits; PostgreSQL
     * refuses FOR UPDATE inside a read-only transaction.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockLive(UUID organizationId, UUID ticketId) {
        return ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AgentTicketView> findLive(UUID organizationId, UUID ticketId) {
        // A run whose ticket row was removed names no ticket, so there is nothing to read.
        if (ticketId == null) {
            return Optional.empty();
        }
        // Read the ticket, deleted or not.
        List<AgentTicketView> tickets = buildViews(organizationId, List.of(ticketId));
        // Only a ticket that is still live gates new work.
        return selectLive(tickets);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AgentTicketView> findAllByIds(UUID organizationId, Collection<UUID> ticketIds) {
        // Without IDs there is nothing to read, so no query runs.
        if (ticketIds.isEmpty()) {
            return Map.of();
        }
        // Read the tickets, deleted ones included.
        List<AgentTicketView> tickets = buildViews(organizationId, ticketIds);
        // Note each ticket under its ID.
        return indexById(tickets);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findAssignedAgentIds(UUID organizationId, UUID ticketId) {
        return ticketAssigneeRepository.findUserIdsOfKind(ticketId, organizationId, UserKind.AGENT);
    }

    private List<AgentTicketView> buildViews(UUID organizationId, Collection<UUID> ticketIds) {
        List<AgentTicketProjection> rows = ticketRepository.findAgentTickets(ticketIds, organizationId);
        List<AgentTicketView> views = new ArrayList<>();
        for (AgentTicketProjection row : rows) {
            views.add(toView(row));
        }
        return views;
    }

    /**
     * A drill, and an incident worked by a playbook, run a procedure instead of changing code, so their build
     * may finish without a pull request.
     */
    private static boolean isWithoutPullRequest(AgentTicketProjection row) {
        TicketType type = TicketType.valueOf(row.getType());
        if (type == TicketType.DRILL) {
            return true;
        }
        return type == TicketType.INCIDENT && row.getIncidentPlaybookId() != null;
    }

    private static Optional<AgentTicketView> selectLive(List<AgentTicketView> tickets) {
        for (AgentTicketView ticket : tickets) {
            if (!ticket.deleted()) {
                return Optional.of(ticket);
            }
        }
        return Optional.empty();
    }

    private static Map<UUID, AgentTicketView> indexById(List<AgentTicketView> tickets) {
        Map<UUID, AgentTicketView> ticketsById = new HashMap<>();
        for (AgentTicketView ticket : tickets) {
            ticketsById.put(ticket.id(), ticket);
        }
        return ticketsById;
    }

    private static AgentTicketView toView(AgentTicketProjection ticket) {
        return new AgentTicketView(ticket.getId(), ticket.getKey(), ticket.getTitle(), ticket.getDescription(),
                AgentTicketStageMapper.toStage(TicketStatus.valueOf(ticket.getStatus())), ticket.getDeleted(),
                ticket.getBoardId(), ticket.getOrganizationId(), isWithoutPullRequest(ticket));
    }
}
