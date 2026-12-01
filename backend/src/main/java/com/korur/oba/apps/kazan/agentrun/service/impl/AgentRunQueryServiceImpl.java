package com.korur.oba.apps.kazan.agentrun.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.helper.AgentRunTicketText;
import com.korur.oba.apps.kazan.agentrun.repository.AgentPlanRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunQueryService;
import com.korur.oba.apps.kazan.agentrun.validator.AgentRunValidator;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;

/**
 * Implementation of agent run read operations.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentRunQueryServiceImpl implements AgentRunQueryService {

    private final AgentRunRepository agentRunRepository;
    private final AgentPlanRepository agentPlanRepository;
    private final TicketQueryService ticketQueryService;
    private final AgentRunValidator agentRunValidator;

    @Override
    public List<AgentRunOfPullRequestProjection> findRunsOfPullRequest(UUID organizationId,
                                                                       String repositoryFullName, int number) {
        return agentRunRepository.findRunsOfPullRequest(organizationId, repositoryFullName, number);
    }

    @Override
    public boolean isTicketChangedSincePlan(UUID organizationId, UUID planId) {
        AgentPlan plan = agentPlanRepository.findByIdAndOrganizationId(planId, organizationId)
                .orElseThrow(() -> agentRunValidator.runNotFound(planId, organizationId));
        Optional<Ticket> ticket = plan.getTicketId() == null ? Optional.empty()
                : ticketQueryService.findEntityById(plan.getTicketId());
        if (ticket.isEmpty()) {
            return true;
        }
        String now = AgentRunTicketText.sha256(ticket.get().getTitle(), ticket.get().getDescription());
        return !now.equals(plan.getTicketSha256());
    }
}
