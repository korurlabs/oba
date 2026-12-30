package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.ticket.constant.helper.KazanAgentTicketAssignerLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.service.AgentTicketAssigner;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Kazan's side of the start of a ticket by an agent's duty: the implementation of {@link AgentTicketAssigner}, which
 * puts the agent on the free ticket it made itself.
 *
 * Bigger picture:
 * Only Skills' start of a ticket by a duty may call it, and no controller may: it does not know who asks, only that
 * the user is an agent of the organization with at least the role MEMBER on the ticket's board, and the ticket is the
 * agent's own and never had an assignee. It publishes no
 * {@link com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent}: agent work would queue a second run for
 * it, and the inbox would tell the agent about the assignment it asked for.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Component
@RequiredArgsConstructor
public class KazanAgentTicketAssigner implements AgentTicketAssigner {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KazanAgentTicketAssigner.class);

    private final TicketRepository ticketRepository;
    private final TicketAssigneeRepository ticketAssigneeRepository;
    private final TicketValidator ticketValidator;
    private final AppAccessValidator appAccessValidator;
    private final UserQueryService userQueryService;
    private final BoardAccessService boardAccessService;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void assignForDutyStart(UUID organizationId, UUID ticketId, UUID agentUserId) {
        // Record which agent is to be put on which ticket.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketAssignerLogConstant.DUTY_START_ASSIGNING, ticketId, agentUserId);
        // An agent that may not open Kazan in this organization cannot work on its tickets.
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(agentUserId));
        // Hold the ticket until the commit, so nobody else is assigned meanwhile; only this organization's is found.
        Optional<UUID> lockedTicketId = ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId);
        // Read the ticket the lock holds; a deleted one or another organization's is refused as not found.
        Optional<Ticket> lockedTicket = findLockedTicket(ticketId, lockedTicketId);
        Ticket ticket = ticketValidator.ensureLiveTicketFound(lockedTicket, ticketId);
        // Asked only while the ticket is held, so an assignment that was in progress is seen; a removed one counts too.
        boolean everAssigned = ticketAssigneeRepository.existsByTicketIdWithDeleted(ticketId);
        // Without a person asking for it, an agent gets only its own ticket that nobody is or was assigned to.
        ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, everAssigned);
        // Only an agent of this organization is put on the ticket, never a person.
        Optional<User> agentOfOrganization = userQueryService.findAgent(organizationId, agentUserId);
        User agent = ticketValidator.ensureAgentOfOrganization(agentOfOrganization, ticketId, agentUserId);
        // An agent that was taken off the ticket's board, or may only view it, gets no work there.
        boardAccessService.verifyBoardAccess(
                organizationId, ticket.getBoard().getId(), agentUserId, BoardMemberRole.MEMBER);
        // Put the agent on the ticket as its only assignee.
        ticket.getAssignees().add(TicketAssignee.builder()
                .ticket(ticket)
                .user(agent)
                .build());
        ticketRepository.save(ticket);
        // Keep a trace of an assignment that no person made.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketAssignerLogConstant.AGENT_ASSIGNED_TO_OWN_TICKET, ticketId, agentUserId);
        // Record that the agent is on the ticket.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketAssignerLogConstant.DUTY_START_ASSIGNED, ticketId, agentUserId);
    }

    // The ticket the lock holds; empty when the organization has no such ticket or it is deleted.
    private Optional<Ticket> findLockedTicket(UUID ticketId, Optional<UUID> lockedTicketId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketAssignerLogConstant.LOCKED_TICKET_FINDING, ticketId);
        Optional<Ticket> lockedTicket = Optional.empty();
        // The read by id knows no organization, so it runs only for a ticket the lock found in this one.
        if (lockedTicketId.isPresent()) {
            lockedTicket = ticketRepository.findById(lockedTicketId.get());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KazanAgentTicketAssignerLogConstant.LOCKED_TICKET_FOUND, ticketId, lockedTicket.isPresent());
        return lockedTicket;
    }
}
