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
import java.util.Set;
import java.util.UUID;

// 4. Internal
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
                null, missionRank, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null);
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

    private TicketCreateRequest drillRequest(Integer intervalMonths) {
        TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.BACKUP_RESTORE, UUID.randomUUID(),
                intervalMonths);
        return new TicketCreateRequest("Title", null, TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.TODO,
                null, MissionRank.M, null, null, null, null, null, null, null, null, null, null, null, null, drill, null,
                null);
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
}
