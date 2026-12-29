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
import com.korur.oba.apps.kazan.ticket.constant.helper.KazanAgentTicketReaderLogConstant;
import com.korur.oba.apps.kazan.ticket.dto.projection.AgentTicketProjection;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketOrigin;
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

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KazanAgentTicketReader.class);

    // Head the parts of a drill in the text an agent works from.
    private static final String SCENARIO_HEADING = "## Scenario\n\n";
    private static final String SUCCESS_CRITERIA_HEADING = "## Success criteria\n\n";
    private static final String PART_SEPARATOR = "\n\n";

    private final TicketRepository ticketRepository;
    private final TicketAssigneeRepository ticketAssigneeRepository;
    private final LoggingService loggingService;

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
    public Optional<AgentTicketOrigin> findOrigin(UUID organizationId, UUID ticketId) {
        // Record which ticket's origin is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KazanAgentTicketReaderLogConstant.ORIGIN_FINDING, ticketId);
        // Only a ticket of this organization that is not deleted has an origin.
        Optional<AgentTicketProjection> liveTicket = findLiveTicket(organizationId, ticketId);
        // Put together who made the ticket, when, and whether anyone is or was on it.
        Optional<AgentTicketOrigin> origin = buildOrigin(ticketId, liveTicket);
        // Record whether the ticket has an origin, to explain a ticket that was not taken.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketReaderLogConstant.ORIGIN_FOUND, ticketId, origin.isPresent());
        return origin;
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

    // The ticket while it sits in the organization and is not deleted; without a ticket id nothing is read.
    private Optional<AgentTicketProjection> findLiveTicket(UUID organizationId, UUID ticketId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketReaderLogConstant.LIVE_TICKET_FINDING, ticketId);
        List<AgentTicketProjection> tickets = List.of();
        // Without a ticket id there is no ticket to read, so no query runs.
        if (ticketId != null) {
            tickets = ticketRepository.findAgentTickets(List.of(ticketId), organizationId);
        }
        Optional<AgentTicketProjection> liveTicket = Optional.empty();
        // The read returns deleted tickets too; only one that is not deleted counts.
        for (AgentTicketProjection ticket : tickets) {
            if (!ticket.getDeleted()) {
                liveTicket = Optional.of(ticket);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketReaderLogConstant.LIVE_TICKET_FOUND, ticketId, liveTicket.isPresent());
        return liveTicket;
    }

    // Who made the ticket, when, whether anyone is or was on it and whether it follows an earlier ticket.
    private Optional<AgentTicketOrigin> buildOrigin(UUID ticketId, Optional<AgentTicketProjection> liveTicket) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketReaderLogConstant.ORIGIN_BUILDING, ticketId);
        Optional<AgentTicketOrigin> origin = Optional.empty();
        // An unknown or deleted ticket has no origin, so its assignees are not read either.
        if (liveTicket.isPresent()) {
            AgentTicketProjection ticket = liveTicket.get();
            // Any assignee counts, a person or an agent, also one that was removed.
            boolean everAssigned = ticketAssigneeRepository.existsByTicketIdWithDeleted(ticketId);
            // A next drill or expiration ticket gets the creator of the one before it, so it is marked.
            boolean successor = ticket.getDrillPreviousTicketId() != null
                    || ticket.getExpirationPreviousTicketId() != null;
            origin = Optional.of(new AgentTicketOrigin(ticket.getCreatedById(), ticket.getCreatedAt(),
                    everAssigned, successor));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketReaderLogConstant.ORIGIN_BUILT, ticketId, origin.isPresent());
        return origin;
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

    /**
     * The text the agent works from: the description, followed by a drill's scenario and success criteria. They
     * are part of what a person approves a plan against, so they travel with the description, whose digest tells
     * that a ticket changed after its plan was written. A ticket without them keeps its description as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static String buildWorkText(AgentTicketProjection ticket) {
        List<String> parts = new ArrayList<>();
        if (ticket.getDescription() != null) {
            parts.add(ticket.getDescription());
        }
        // What the drill rehearses.
        if (ticket.getDrillScenario() != null) {
            parts.add(SCENARIO_HEADING + ticket.getDrillScenario());
        }
        // What must be true for the drill to count as passed.
        if (ticket.getDrillSuccessCriteria() != null) {
            parts.add(SUCCESS_CRITERIA_HEADING + ticket.getDrillSuccessCriteria());
        }
        // A ticket without any text has no description, which is not the same as an empty one.
        if (parts.isEmpty()) {
            return null;
        }
        return String.join(PART_SEPARATOR, parts);
    }

    private static AgentTicketView toView(AgentTicketProjection ticket) {
        return new AgentTicketView(ticket.getId(), ticket.getKey(), ticket.getTitle(), buildWorkText(ticket),
                AgentTicketStageMapper.toStage(TicketStatus.valueOf(ticket.getStatus())), ticket.getDeleted(),
                ticket.getBoardId(), ticket.getOrganizationId(), isWithoutPullRequest(ticket));
    }
}
