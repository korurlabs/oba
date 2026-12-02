package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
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
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicketAssignee;
import com.korur.oba.apps.kaya.agentwork.repository.AgentTicketAssigneeRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentTicketRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;

/**
 * Implementation of the reads of Kaya's copy of agent tickets.
 */
@Service
@RequiredArgsConstructor
public class AgentTicketQueryServiceImpl implements AgentTicketQueryService {

    private final AgentTicketRepository agentTicketRepository;
    private final AgentTicketAssigneeRepository agentTicketAssigneeRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<AgentTicket> findLive(UUID ticketId) {
        return ticketId == null ? Optional.empty() : agentTicketRepository.findByIdAndDeletedAtIsNull(ticketId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AgentTicket> findAllByIds(Collection<UUID> ticketIds) {
        if (ticketIds.isEmpty()) {
            return Map.of();
        }
        return agentTicketRepository.findAllById(ticketIds).stream()
                .collect(Collectors.toMap(AgentTicket::getId, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AgentTicket> findLiveOnBoard(UUID organizationId, UUID boardId, UUID ticketId) {
        return findLive(ticketId)
                .filter((AgentTicket ticket) -> organizationId.equals(ticket.getOrganizationId())
                        && boardId.equals(ticket.getBoardId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findAssignedAgentIds(UUID ticketId) {
        return agentTicketAssigneeRepository.findAllByTicketId(ticketId).stream()
                .map(AgentTicketAssignee::getAgentUserId)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isLive(UUID organizationId, UUID ticketId) {
        return agentTicketRepository.existsByIdAndOrganizationIdAndDeletedAtIsNull(ticketId, organizationId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAgentAssigned(UUID ticketId, UUID agentUserId) {
        return agentTicketAssigneeRepository.existsByTicketIdAndAgentUserId(ticketId, agentUserId);
    }
}
