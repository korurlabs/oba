package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;

class TicketCreateRequestUnitTest {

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

    private TicketCreateRequest request(MissionRank missionRank) {
        return new TicketCreateRequest("Title", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                null, missionRank, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    void validate_missionRankNull_returnsMissionRankViolation() {
        // Arrange
        TicketCreateRequest request = request(null);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        ConstraintViolation<TicketCreateRequest> violation = violations.iterator().next();
        assertEquals("missionRank", violation.getPropertyPath().toString());
        assertEquals("Mission rank is required", violation.getMessage());
    }

    @Test
    void validate_missionRankSet_returnsNoViolations() {
        // Arrange
        TicketCreateRequest request = request(MissionRank.M);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertTrue(violations.isEmpty());
    }

    private static List<UUID> idsOf(int count) {
        List<UUID> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            ids.add(UUID.randomUUID());
        }
        return ids;
    }

    private static TicketCreateRequest requestWithIds(List<UUID> assigneeIds, List<UUID> reviewerIds,
            List<UUID> labelIds) {
        return new TicketCreateRequest("Title", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                null, MissionRank.M, null, null, null, null, null, null, null, null, null, null, null, assigneeIds,
                reviewerIds, labelIds, null, null);
    }

    @Test
    void validate_moreAssigneesThanTheLimit_returnsAssigneeIdsViolation() {
        // Arrange: one assignee more than a ticket takes.
        TicketCreateRequest request = requestWithIds(idsOf(TicketConstant.ASSIGNEE_IDS_MAX_SIZE + 1), null, null);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        ConstraintViolation<TicketCreateRequest> violation = violations.iterator().next();
        assertEquals("assigneeIds", violation.getPropertyPath().toString());
        assertEquals(TicketConstant.ASSIGNEE_IDS_SIZE_MESSAGE, violation.getMessage());
    }

    @Test
    void validate_assigneesAtTheLimit_returnsNoViolations() {
        // Arrange
        TicketCreateRequest request = requestWithIds(idsOf(TicketConstant.ASSIGNEE_IDS_MAX_SIZE), null, null);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertTrue(violations.isEmpty());
    }

    @Test
    void validate_moreReviewersThanTheLimit_returnsReviewerIdsViolation() {
        // Arrange: one reviewer more than a ticket takes.
        TicketCreateRequest request = requestWithIds(null, idsOf(TicketConstant.REVIEWER_IDS_MAX_SIZE + 1), null);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        ConstraintViolation<TicketCreateRequest> violation = violations.iterator().next();
        assertEquals("reviewerIds", violation.getPropertyPath().toString());
        assertEquals(TicketConstant.REVIEWER_IDS_SIZE_MESSAGE, violation.getMessage());
    }

    @Test
    void validate_moreLabelsThanTheLimit_returnsLabelIdsViolation() {
        // Arrange: one label more than a ticket takes.
        TicketCreateRequest request = requestWithIds(null, null, idsOf(TicketConstant.LABEL_IDS_MAX_SIZE + 1));

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        ConstraintViolation<TicketCreateRequest> violation = violations.iterator().next();
        assertEquals("labelIds", violation.getPropertyPath().toString());
        assertEquals(TicketConstant.LABEL_IDS_SIZE_MESSAGE, violation.getMessage());
    }

    @Test
    void validate_nullAssigneeId_returnsViolation() {
        // Arrange: a null id would otherwise reach the membership check and fail there.
        List<UUID> assigneeIds = new ArrayList<>();
        assigneeIds.add(null);
        TicketCreateRequest request = requestWithIds(assigneeIds, null, null);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        assertEquals("Assignee id must not be null", violations.iterator().next().getMessage());
    }

    private TicketCreateRequest drillRequest(Integer intervalMonths) {
        TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, UUID.randomUUID(), null,
                intervalMonths, null, null, null, null, null);
        return new TicketCreateRequest("Title", null, TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.TODO,
                null, MissionRank.M, null, null, null, null, null, null, null, null, null, null, null, null, null, null, drill, null);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 37})
    void validate_drillIntervalOutOfRange_returnsIntervalViolation(int intervalMonths) {
        // Arrange: a drill repeated more often than monthly or less often than every three years.
        TicketCreateRequest request = drillRequest(intervalMonths);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        assertEquals("drill.intervalMonths", violations.iterator().next().getPropertyPath().toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 36})
    void validate_drillIntervalAtTheBounds_returnsNoViolations(int intervalMonths) {
        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(drillRequest(intervalMonths));

        // Assert
        assertTrue(violations.isEmpty());
    }

    @Test
    void validate_oneOffDrill_returnsNoViolations() {
        // Act: a drill without an interval is a one-off.
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(drillRequest(null));

        // Assert
        assertTrue(violations.isEmpty());
    }

    private TicketCreateRequest chaosRequest(String hypothesis, String scope, String allowedFaults,
                                             String abortConditions, String rollback) {
        TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, null, null, hypothesis,
                scope, allowedFaults, abortConditions, rollback);
        return new TicketCreateRequest("Title", null, TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.TODO,
                null, MissionRank.M, null, null, null, null, null, null, null, null, null, null, null, null, null, null, drill, null);
    }

    @Test
    void validate_chaosFieldsAtTheirLimits_returnsNoViolations() {
        // Arrange: each experiment field exactly as long as it may be.
        TicketCreateRequest request = chaosRequest("h".repeat(TicketConstant.DRILL_HYPOTHESIS_MAX_LENGTH),
                "s".repeat(TicketConstant.DRILL_SCOPE_MAX_LENGTH),
                "f".repeat(TicketConstant.DRILL_ALLOWED_FAULTS_MAX_LENGTH),
                "a".repeat(TicketConstant.DRILL_ABORT_CONDITIONS_MAX_LENGTH),
                "r".repeat(TicketConstant.DRILL_ROLLBACK_MAX_LENGTH));

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertTrue(violations.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"})
    void validate_chaosFieldOverItsLimit_returnsViolationOnThatField(String field) {
        // Arrange: one experiment field one character over its limit, the others short.
        String hypothesis = "Holds";
        String scope = "Staging";
        String allowedFaults = "Kill a pod";
        String abortConditions = "Errors";
        String rollback = "Restart";
        if (field.equals("hypothesis")) {
            hypothesis = "h".repeat(TicketConstant.DRILL_HYPOTHESIS_MAX_LENGTH + 1);
        } else if (field.equals("scope")) {
            scope = "s".repeat(TicketConstant.DRILL_SCOPE_MAX_LENGTH + 1);
        } else if (field.equals("allowedFaults")) {
            allowedFaults = "f".repeat(TicketConstant.DRILL_ALLOWED_FAULTS_MAX_LENGTH + 1);
        } else if (field.equals("abortConditions")) {
            abortConditions = "a".repeat(TicketConstant.DRILL_ABORT_CONDITIONS_MAX_LENGTH + 1);
        } else {
            rollback = "r".repeat(TicketConstant.DRILL_ROLLBACK_MAX_LENGTH + 1);
        }
        TicketCreateRequest request = chaosRequest(hypothesis, scope, allowedFaults, abortConditions, rollback);

        // Act
        Set<ConstraintViolation<TicketCreateRequest>> violations = validator.validate(request);

        // Assert
        assertEquals(1, violations.size());
        assertEquals("drill." + field, violations.iterator().next().getPropertyPath().toString());
    }
}
