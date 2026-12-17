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
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;

/**
 * The feedback of a plan for a reader who may not read the plan user's sessions keeps everything the reviewer wrote.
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
}
