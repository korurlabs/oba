package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentTicketServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicketAssignee;
import com.korur.oba.apps.kaya.agentwork.repository.AgentTicketAssigneeRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentTicketRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketClosure;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Implementation of Kaya's copy of agent tickets. The ticket app locks the ticket's row before it
 * publishes a change, so two writes of the same copy never race: the second reads the first one's row.
 * Writes go through the persistence context, so a run service that read the copy earlier in the same
 * transaction sees the change.
 */
@Service
@RequiredArgsConstructor
public class AgentTicketServiceImpl implements AgentTicketService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTicketServiceImpl.class);

    private final AgentTicketRepository agentTicketRepository;
    private final AgentTicketAssigneeRepository agentTicketAssigneeRepository;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public void recordTicket(UUID organizationId, UUID boardId, UUID ticketId, String key, String title,
                             String description, AgentTicketStage stage) {
        Optional<AgentTicket> found = agentTicketRepository.findById(ticketId);
        boolean inserted = false;
        if (found.isEmpty()) {
            inserted = agentTicketRepository.insertIfAbsent(ticketId, organizationId, boardId, key, title,
                    description, stage.name()) > 0;
            found = agentTicketRepository.findById(ticketId);
        }
        // The insert leaves a row whichever transaction stored it. The copy is changed through the managed
        // entity, so a run service that read it earlier in this transaction sees the change.
        AgentTicket ticket = found.orElseThrow();
        ticket.setBoardId(boardId);
        ticket.setKey(key);
        ticket.setTitle(title);
        ticket.setDescription(description);
        ticket.setStage(stage);
        ticket.setDeletedAt(null);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentTicketServiceLogConstant.TICKET_RECORDED,
                ticketId, key, stage, inserted);
    }

    @Override
    @Transactional
    public boolean recordAssigned(UUID organizationId, UUID boardId, UUID ticketId, String key, String title,
                                  String description, AgentTicketStage stage, UUID assigneeUserId) {
        // People are the usual assignees and agent work keeps no copy of their tickets.
        if (userQueryService.findAgent(organizationId, assigneeUserId).isEmpty()) {
            return false;
        }
        recordTicket(organizationId, boardId, ticketId, key, title, description, stage);
        if (!agentTicketAssigneeRepository.existsByTicketIdAndAgentUserId(ticketId, assigneeUserId)) {
            agentTicketAssigneeRepository.save(AgentTicketAssignee.builder()
                    .ticketId(ticketId)
                    .agentUserId(assigneeUserId)
                    .build());
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentTicketServiceLogConstant.AGENT_ASSIGNED_RECORDED,
                ticketId, assigneeUserId);
        return true;
    }

    @Override
    @Transactional
    public void recordUnassigned(UUID ticketId, List<UUID> userIds) {
        long removed = agentTicketAssigneeRepository.deleteByTicketIdAndAgentUserIdIn(ticketId, userIds);
        if (removed > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentTicketServiceLogConstant.ASSIGNEES_REMOVED,
                    ticketId, removed);
        }
    }

    @Override
    @Transactional
    public void recordClosed(List<UUID> ticketIds, AgentTicketClosure closure) {
        List<AgentTicket> tickets = agentTicketRepository.findAllById(ticketIds);
        if (tickets.isEmpty()) {
            return;
        }
        Instant now = Instant.now(clock);
        for (AgentTicket ticket : tickets) {
            if (closure == AgentTicketClosure.DONE) {
                ticket.setStage(AgentTicketStage.DONE);
            } else if (ticket.getDeletedAt() == null) {
                ticket.setDeletedAt(now);
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentTicketServiceLogConstant.TICKETS_CLOSED,
                ticketIds, closure);
    }
}
