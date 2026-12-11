package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.plan.event.AgentPlanSubmittedEvent;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

@ExtendWith(MockitoExtension.class)
class AgentPlanSubmittedListenerUnitTest {

    @Mock
    private AgentReviewValidator agentReviewValidator;
    @Mock
    private PlanQueryService planQueryService;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentRoutineService agentRoutineService;

    private final AgentReviewProperties agentReviewProperties = new AgentReviewProperties();
    private AgentPlanSubmittedListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.fromString("2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e");
    private final UUID versionId = UUID.fromString("7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f");
    private final UUID reviewerAgentUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        listener = new AgentPlanSubmittedListener(agentReviewProperties, agentReviewValidator, planQueryService,
                agentTicketReader, agentRoutineService, new LoggingService());
    }

    /** The plan changes korurlabs/oba, which is on the review list. */
    private void planOfAListedRepository() {
        when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn("korurlabs/oba");
        when(agentReviewValidator.isRepositoryListed("korurlabs/oba")).thenReturn(true);
    }

    private AgentTicketView ticket() {
        return new AgentTicketView(ticketId, "ACME-241", "Add the plan review", null, null, false, UUID.randomUUID(),
                organizationId, false);
    }

    @Nested
    @DisplayName("Asking the reviewer agent for a verdict on a new agent plan version")
    class OnAgentPlanSubmitted {

        @Test
        @DisplayName("With a reviewer agent configured and the ticket live, the reviewer's routine is fired once "
                + "with the plan review text naming the plan, the version and the ticket key")
        void reviewerConfigured_firesOnceWithThePlanReviewText() {
            // Arrange: a configured reviewer agent, a live ticket and a routine that accepts the fire.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            planOfAListedRepository();
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket()));
            String fireText = "{\"v\":1,\"kind\":\"PLAN_REVIEW\",\"planId\":\"" + planId + "\",\"versionId\":\""
                    + versionId + "\",\"ticket\":\"ACME-241\"}";
            when(agentRoutineService.fire(organizationId, reviewerAgentUserId, fireText)).thenReturn(
                    Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session", "url")));

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: the reviewer's routine is fired once, in the plan's organization, with exactly that text.
            verify(agentRoutineService).fire(organizationId, reviewerAgentUserId, fireText);
        }

        @Test
        @DisplayName("Without a configured reviewer agent nothing is fired and the ticket is not read, so the plan "
                + "waits for an admin")
        void noReviewerConfigured_firesNothing() {
            // Arrange: no reviewer agent is configured.
            agentReviewProperties.setAgentUserId(null);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired, and neither the repository nor the ticket is read.
            verifyNoInteractions(agentRoutineService, agentTicketReader, planQueryService);
        }

        @Test
        @DisplayName("A plan for a repository not on the review list fires nothing and its ticket is not read, so "
                + "the plan waits for an admin")
        void repositoryNotListed_firesNothing() {
            // Arrange: a configured reviewer agent, and a plan in korurlabs/other, which it does not review.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn("korurlabs/other");
            when(agentReviewValidator.isRepositoryListed("korurlabs/other")).thenReturn(false);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired and no ticket is read.
            verifyNoInteractions(agentRoutineService, agentTicketReader);
        }

        @Test
        @DisplayName("A plan that names no repository any more fires nothing and its ticket is not read")
        void noRepository_firesNothing() {
            // Arrange: a configured reviewer agent, and a plan removed since with its repository, which is on no list.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn(null);
            when(agentReviewValidator.isRepositoryListed(null)).thenReturn(false);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired and no ticket is read.
            verifyNoInteractions(agentRoutineService, agentTicketReader);
        }

        @Test
        @DisplayName("A ticket deleted since the version was stored fires nothing")
        void ticketDeletedSince_firesNothing() {
            // Arrange: a configured reviewer agent, and a ticket that is no longer live.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            planOfAListedRepository();
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired.
            verify(agentRoutineService, never()).fire(any(), any(), anyString());
        }
    }
}
