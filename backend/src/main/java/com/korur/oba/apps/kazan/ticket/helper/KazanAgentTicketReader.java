package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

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
 * {@link AgentTicketStageMapper}, and the type only as whether the ticket runs a drill, so Kazan's ticket
 * entity never leaves this app.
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
        if (ticketId == null) {
            return Optional.empty();
        }
        return ticketRepository.findAgentTickets(List.of(ticketId), organizationId).stream()
                .map(KazanAgentTicketReader::toView)
                .filter((AgentTicketView ticket) -> !ticket.deleted())
                .findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AgentTicketView> findAllByIds(UUID organizationId, Collection<UUID> ticketIds) {
        if (ticketIds.isEmpty()) {
            return Map.of();
        }
        return ticketRepository.findAgentTickets(ticketIds, organizationId).stream()
                .map(KazanAgentTicketReader::toView)
                .collect(Collectors.toMap(AgentTicketView::id, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findAssignedAgentIds(UUID organizationId, UUID ticketId) {
        return ticketAssigneeRepository.findUserIdsOfKind(ticketId, organizationId, UserKind.AGENT);
    }

    private static AgentTicketView toView(AgentTicketProjection ticket) {
        boolean drill = TicketType.valueOf(ticket.getType()) == TicketType.DRILL;
        return new AgentTicketView(ticket.getId(), ticket.getKey(), ticket.getTitle(), ticket.getDescription(),
                AgentTicketStageMapper.toStage(TicketStatus.valueOf(ticket.getStatus())), ticket.getDeleted(),
                ticket.getBoardId(), ticket.getOrganizationId(), drill);
    }
}
