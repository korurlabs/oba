package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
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
    public boolean isLive(UUID organizationId, UUID ticketId) {
        return agentTicketRepository.existsByIdAndOrganizationIdAndDeletedAtIsNull(ticketId, organizationId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAgentAssigned(UUID ticketId, UUID agentUserId) {
        return agentTicketAssigneeRepository.existsByTicketIdAndAgentUserId(ticketId, agentUserId);
    }
}
