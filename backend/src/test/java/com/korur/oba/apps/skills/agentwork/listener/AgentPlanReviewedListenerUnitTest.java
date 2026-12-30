package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.plan.event.AgentPlanReviewedEvent;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class AgentPlanReviewedListenerUnitTest {

    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentRunService agentRunService;

    private AgentPlanReviewedListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID planVersionId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        listener = new AgentPlanReviewedListener(agentPlanVersionRepository, agentRunService, new LoggingService());
    }

    /**
     * A reviewed plan version that agent work has a row for queues the run of that row's ticket, with the row's
     * organization, ticket and id.
     */
    @Test
    void onAgentPlanReviewed_versionOfTheRunTable_queuesTheRunOfItsTicket() {
        UUID rowId = UUID.randomUUID();
        AgentPlanVersion row = AgentPlanVersion.builder().id(rowId).organizationId(organizationId).ticketId(ticketId)
                .build();
        when(agentPlanVersionRepository.findByPlanVersionId(planVersionId)).thenReturn(Optional.of(row));

        listener.onAgentPlanReviewed(new AgentPlanReviewedEvent(organizationId, ticketId, planId, planVersionId));

        verify(agentRunService).queueAfterDecision(organizationId, ticketId, rowId);
    }

    /**
     * A reviewed plan version that agent work has no row for queues no run.
     */
    @Test
    void onAgentPlanReviewed_noRowForTheVersion_queuesNothing() {
        when(agentPlanVersionRepository.findByPlanVersionId(planVersionId)).thenReturn(Optional.empty());

        listener.onAgentPlanReviewed(new AgentPlanReviewedEvent(organizationId, ticketId, planId, planVersionId));

        verifyNoInteractions(agentRunService);
    }

    /**
     * A failure to queue the run is not re-thrown once the queue was tried, because the decision has committed and
     * stays, and no caller waits for this listener.
     */
    @Test
    void onAgentPlanReviewed_queueingFails_doesNotRethrow() {
        UUID rowId = UUID.randomUUID();
        AgentPlanVersion row = AgentPlanVersion.builder().id(rowId).organizationId(organizationId).ticketId(ticketId)
                .build();
        when(agentPlanVersionRepository.findByPlanVersionId(planVersionId)).thenReturn(Optional.of(row));
        doThrow(new IllegalStateException("queue down")).when(agentRunService).queueAfterDecision(organizationId, ticketId, rowId);

        assertDoesNotThrow(() -> listener.onAgentPlanReviewed(
                new AgentPlanReviewedEvent(organizationId, ticketId, planId, planVersionId)));

        verify(agentRunService).queueAfterDecision(organizationId, ticketId, rowId);
    }
}
