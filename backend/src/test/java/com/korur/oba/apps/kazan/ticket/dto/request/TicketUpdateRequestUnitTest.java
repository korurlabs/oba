package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.support.TicketUpdateRequestBuilder;

class TicketUpdateRequestUnitTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidatorFactory() {
        validatorFactory.close();
    }

    private static TicketUpdateRequest requestWithPercentage(Integer percentage) {
        Ticket ticket = Ticket.builder().id(UUID.randomUUID()).title("Title").type(TicketType.FEATURE)
                .status(TicketStatus.TODO).priority(TicketPriority.MEDIUM).missionRank(MissionRank.M).build();
        return TicketUpdateRequestBuilder.resending(ticket).percentage(percentage).build();
    }

    @Nested
    @DisplayName("Validating the percentage of a full ticket update")
    class Percentage {

        @Test
        @DisplayName("A full update without a percentage is refused, because the stored percentage has no empty state")
        void percentageNull_returnsPercentageRequiredViolation() {
            // Arrange: the client leaves the percentage out.
            TicketUpdateRequest request = requestWithPercentage(null);

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertEquals(1, violations.size());
            ConstraintViolation<TicketUpdateRequest> violation = violations.iterator().next();
            assertEquals("percentage", violation.getPropertyPath().toString());
            assertEquals("Percentage is required", violation.getMessage());
        }

        @ParameterizedTest
        @ValueSource(ints = {-1, 101})
        @DisplayName("A percentage below 0 or above 100 is refused")
        void percentageOutOfRange_returnsPercentageViolation(int percentage) {
            // Arrange
            TicketUpdateRequest request = requestWithPercentage(percentage);

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertEquals(1, violations.size());
            assertEquals("percentage", violations.iterator().next().getPropertyPath().toString());
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 100})
        @DisplayName("A percentage of 0 or 100 is accepted")
        void percentageAtTheBounds_returnsNoViolations(int percentage) {
            // Arrange
            TicketUpdateRequest request = requestWithPercentage(percentage);

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertTrue(violations.isEmpty());
        }
    }
}
