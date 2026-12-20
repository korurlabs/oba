package com.korur.oba.apps.kaya.plan.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * The feedback of a plan for a reader who may not read the plan user's sessions keeps everything the reviewer wrote.
 * A row of the plans list names the ticket of an agent plan by key and board.
 */
class PlanMapperUnitTest {

    private final PlanMapper planMapper = Mappers.getMapper(PlanMapper.class);

    @Nested
    @DisplayName("Building feedback without the session that received it")
    class ToFeedbackResponseWithoutDelivery {

        @Test
        @DisplayName("The receiving session is dropped and every other field is kept")
        void deliveredFeedback_dropsOnlyTheDeliveredSessionId() {
            // Arrange
            Instant deliveredAt = Instant.parse("2026-10-25T09:20:00Z");
            PlanFeedbackResponse feedback = new PlanFeedbackResponse(UUID.randomUUID(), 2,
                    new PlanReferenceResponse(UUID.randomUUID(), "Bo"), PlanFeedbackDecision.REQUEST_CHANGES,
                    "Split step 3", 3, 4, "quoted text", Instant.parse("2026-10-25T09:10:00Z"), deliveredAt,
                    "session-of-ada");

            // Act
            PlanFeedbackResponse withoutDelivery = planMapper.toFeedbackResponseWithoutDelivery(feedback);

            // Assert
            assertNull(withoutDelivery.deliveredSessionId());
            assertEquals(feedback.id(), withoutDelivery.id());
            assertEquals(2, withoutDelivery.versionNumber());
            assertEquals(feedback.reviewer(), withoutDelivery.reviewer());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, withoutDelivery.decision());
            assertEquals("Split step 3", withoutDelivery.comment());
            assertEquals(3, withoutDelivery.lineStart());
            assertEquals(4, withoutDelivery.lineEnd());
            assertEquals("quoted text", withoutDelivery.quote());
            assertEquals(feedback.createdAt(), withoutDelivery.createdAt());
            assertEquals(deliveredAt, withoutDelivery.deliveredAt());
        }

        @Test
        @DisplayName("Feedback that waits for delivery stays without a session and without a delivery time")
        void waitingFeedback_staysUndelivered() {
            // Arrange
            PlanFeedbackResponse feedback = new PlanFeedbackResponse(UUID.randomUUID(), 1,
                    new PlanReferenceResponse(UUID.randomUUID(), "Bo"), PlanFeedbackDecision.COMMENT, "Nice", null,
                    null, null, Instant.parse("2026-10-25T09:10:00Z"), null, null);

            // Act
            PlanFeedbackResponse withoutDelivery = planMapper.toFeedbackResponseWithoutDelivery(feedback);

            // Assert
            assertNull(withoutDelivery.deliveredSessionId());
            assertNull(withoutDelivery.deliveredAt());
            assertEquals("Nice", withoutDelivery.comment());
        }
    }

    @Nested
    @DisplayName("Building a row of the plans list")
    class ToListResponse {

        private Plan plan(PlanKind kind, UUID ticketId) {
            return Plan.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .repositoryId(UUID.randomUUID()).kind(kind).title("Change the lookup").ticketId(ticketId)
                    .userId(UUID.randomUUID()).latestVersionNumber(1).build();
        }

        @Test
        @DisplayName("A row of an agent plan names its ticket by key and board")
        void agentPlanWithTicket_namesTheTicketByKeyAndBoard() {
            // Arrange: an agent plan of a ticket on a board.
            UUID ticketId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            Plan plan = plan(PlanKind.AGENT, ticketId);
            AgentTicketView ticket = new AgentTicketView(ticketId, "KZN-311", "Title", null, AgentTicketStage.TODO,
                    false, boardId, plan.getOrganizationId(), false);

            // Act: the plan is mapped to its row with its ticket.
            PlanListResponse row = planMapper.toListResponse(plan, null, null, null, ticket);

            // Assert: the row carries the ticket's id, key and board.
            assertEquals(ticketId, row.ticketId());
            assertEquals("KZN-311", row.ticketKey());
            assertEquals(boardId, row.ticketBoardId());
        }

        @Test
        @DisplayName("A row of a plan without a ticket names no ticket key and no board")
        void planWithoutTicket_namesNoTicketKeyOrBoard() {
            // Arrange: a spec plan, which has no ticket.
            Plan plan = plan(PlanKind.SPEC, null);

            // Act: the plan is mapped to its row without a ticket.
            PlanListResponse row = planMapper.toListResponse(plan, null, null, null, null);

            // Assert: no ticket is named.
            assertNull(row.ticketId());
            assertNull(row.ticketKey());
            assertNull(row.ticketBoardId());
        }
    }
}
