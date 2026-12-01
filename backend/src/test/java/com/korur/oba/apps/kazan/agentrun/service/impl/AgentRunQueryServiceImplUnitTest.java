package com.korur.oba.apps.kazan.agentrun.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;
import com.korur.oba.apps.kazan.agentrun.helper.AgentRunTicketText;
import com.korur.oba.apps.kazan.agentrun.repository.AgentPlanRepository;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.validator.AgentRunValidator;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AgentRunQueryServiceImplUnitTest {

    private static final String TITLE = "Add export";
    private static final String DESCRIPTION = "Export the board as CSV.";

    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanRepository agentPlanRepository;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private LoggingService loggingService;

    private AgentRunQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AgentRunQueryServiceImpl(agentRunRepository, agentPlanRepository, ticketQueryService,
                new AgentRunValidator(loggingService));
    }

    private void planMadeFrom(String title, String description) {
        AgentPlan plan = AgentPlan.builder()
                .id(planId)
                .organizationId(organizationId)
                .ticketId(ticketId)
                .ticketSha256(AgentRunTicketText.sha256(title, description))
                .build();
        when(agentPlanRepository.findByIdAndOrganizationId(planId, organizationId)).thenReturn(Optional.of(plan));
    }

    private void ticketReads(String title, String description) {
        when(ticketQueryService.findEntityById(ticketId))
                .thenReturn(Optional.of(Ticket.builder().id(ticketId).title(title).description(description).build()));
    }

    @Test
    void isTicketChangedSincePlan_ticketUnchanged_returnsFalse() {
        planMadeFrom(TITLE, DESCRIPTION);
        ticketReads(TITLE, DESCRIPTION);

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isFalse();
    }

    @Test
    void isTicketChangedSincePlan_descriptionEditedAfterThePlan_returnsTrue() {
        planMadeFrom(TITLE, DESCRIPTION);
        ticketReads(TITLE, DESCRIPTION + " Also Excel.");

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isTrue();
    }

    @Test
    void isTicketChangedSincePlan_ticketDeleted_returnsTrue() {
        planMadeFrom(TITLE, DESCRIPTION);
        when(ticketQueryService.findEntityById(ticketId)).thenReturn(Optional.empty());

        assertThat(service.isTicketChangedSincePlan(organizationId, planId)).isTrue();
    }

    @Test
    void isTicketChangedSincePlan_planOfAnotherOrganization_throws404() {
        when(agentPlanRepository.findByIdAndOrganizationId(planId, organizationId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.isTicketChangedSincePlan(organizationId, planId))
                .isInstanceOf(NotFoundException.class);
    }
}
