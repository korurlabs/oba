package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;

/**
 * Purpose:
 * Pins that a request to start work on a ticket is refused when it names no ticket.
 *
 * Bigger picture:
 * The ticket id is the only value a session sends, so without it there is nothing to start. The message tells the
 * session which value is missing.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("The request that starts work on a ticket")
class AgentRunTicketStartRequestValidationUnitTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Nested
    @DisplayName("Validating the request")
    class Validate {

        @Test
        @DisplayName("A request without a ticket is refused on the ticket id, with the required message")
        void missingTicketId_isInvalid() {
            // Arrange: a request that names no ticket.
            AgentRunTicketStartRequest request = new AgentRunTicketStartRequest(null);

            // Act: the request is validated as the API does before it starts anything.
            Set<ConstraintViolation<AgentRunTicketStartRequest>> violations = validator.validate(request);

            // Assert: the ticket id is the only thing refused, and the message says that it is required.
            assertThat(violations).hasSize(1);
            ConstraintViolation<AgentRunTicketStartRequest> violation = violations.iterator().next();
            assertThat(violation.getPropertyPath().toString()).isEqualTo("ticketId");
            assertThat(violation.getMessage()).isEqualTo(AgentRunConstant.TICKET_ID_REQUIRED_MESSAGE);
        }

        @Test
        @DisplayName("A request that names a ticket is accepted")
        void givenTicketId_isValid() {
            // Arrange: a request that names a ticket.
            AgentRunTicketStartRequest request = new AgentRunTicketStartRequest(UUID.randomUUID());

            // Act: the request is validated as the API does before it starts anything.
            Set<ConstraintViolation<AgentRunTicketStartRequest>> violations = validator.validate(request);

            // Assert: nothing is refused.
            assertThat(violations).isEmpty();
        }
    }
}
