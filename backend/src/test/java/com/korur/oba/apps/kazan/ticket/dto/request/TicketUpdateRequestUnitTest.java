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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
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

    private static List<UUID> idsOf(int count) {
        List<UUID> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            ids.add(UUID.randomUUID());
        }
        return ids;
    }

    private static TicketUpdateRequestBuilder resendingATicket() {
        Ticket ticket = Ticket.builder().id(UUID.randomUUID()).title("Title").type(TicketType.FEATURE)
                .status(TicketStatus.TODO).priority(TicketPriority.MEDIUM).missionRank(MissionRank.M).build();
        return TicketUpdateRequestBuilder.resending(ticket);
    }

    @Nested
    @DisplayName("Validating the assignees of a full ticket update")
    class Assignees {

        @Test
        @DisplayName("More assignees than a ticket takes are refused, because each one is notified")
        void moreAssigneesThanTheLimit_returnsAssigneeIdsViolation() {
            // Arrange: one assignee more than a ticket takes.
            TicketUpdateRequest request = resendingATicket()
                    .assigneeIds(idsOf(TicketConstant.ASSIGNEE_IDS_MAX_SIZE + 1)).build();

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertEquals(1, violations.size());
            ConstraintViolation<TicketUpdateRequest> violation = violations.iterator().next();
            assertEquals("assigneeIds", violation.getPropertyPath().toString());
            assertEquals(TicketConstant.ASSIGNEE_IDS_SIZE_MESSAGE, violation.getMessage());
        }

        @Test
        @DisplayName("As many assignees as a ticket takes are accepted")
        void assigneesAtTheLimit_returnsNoViolations() {
            // Arrange
            TicketUpdateRequest request = resendingATicket()
                    .assigneeIds(idsOf(TicketConstant.ASSIGNEE_IDS_MAX_SIZE)).build();

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertTrue(violations.isEmpty());
        }
    }

    @Nested
    @DisplayName("Validating the reviewers and labels of a full ticket update")
    class ReviewersAndLabels {

        @Test
        @DisplayName("More reviewers than a ticket takes are refused, because each one is checked in the request")
        void moreReviewersThanTheLimit_returnsReviewerIdsViolation() {
            // Arrange: one reviewer more than a ticket takes.
            TicketUpdateRequest request = resendingATicket()
                    .reviewerIds(idsOf(TicketConstant.REVIEWER_IDS_MAX_SIZE + 1)).build();

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertEquals(1, violations.size());
            ConstraintViolation<TicketUpdateRequest> violation = violations.iterator().next();
            assertEquals("reviewerIds", violation.getPropertyPath().toString());
            assertEquals(TicketConstant.REVIEWER_IDS_SIZE_MESSAGE, violation.getMessage());
        }

        @Test
        @DisplayName("As many reviewers as a ticket takes are accepted")
        void reviewersAtTheLimit_returnsNoViolations() {
            // Arrange
            TicketUpdateRequest request = resendingATicket()
                    .reviewerIds(idsOf(TicketConstant.REVIEWER_IDS_MAX_SIZE)).build();

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertTrue(violations.isEmpty());
        }

        @Test
        @DisplayName("More labels than a ticket takes are refused, because each one is checked in the request")
        void moreLabelsThanTheLimit_returnsLabelIdsViolation() {
            // Arrange: one label more than a ticket takes.
            TicketUpdateRequest request = resendingATicket()
                    .labelIds(idsOf(TicketConstant.LABEL_IDS_MAX_SIZE + 1)).build();

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertEquals(1, violations.size());
            ConstraintViolation<TicketUpdateRequest> violation = violations.iterator().next();
            assertEquals("labelIds", violation.getPropertyPath().toString());
            assertEquals(TicketConstant.LABEL_IDS_SIZE_MESSAGE, violation.getMessage());
        }

        @Test
        @DisplayName("As many labels as a ticket takes are accepted")
        void labelsAtTheLimit_returnsNoViolations() {
            // Arrange
            TicketUpdateRequest request = resendingATicket()
                    .labelIds(idsOf(TicketConstant.LABEL_IDS_MAX_SIZE)).build();

            // Act
            Set<ConstraintViolation<TicketUpdateRequest>> violations = validator.validate(request);

            // Assert
            assertTrue(violations.isEmpty());
        }
    }
}
