package com.korur.oba.shrine.organization.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Pins the shape of a member update: positions are a required list of at most every position, each at most once.
 *
 * Bigger picture:
 * The list replaces the stored positions, so a missing list must not read as "clear them", and a repeated value
 * would hide a client error.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
class OrganizationMemberUpdateRequestUnitTest {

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

    private Set<String> violatedProperties(List<OrganizationMemberPosition> positions) {
        Set<String> properties = new HashSet<>();
        for (ConstraintViolation<OrganizationMemberUpdateRequest> violation
                : validator.validate(new OrganizationMemberUpdateRequest(positions))) {
            properties.add(violation.getPropertyPath().toString());
        }
        return properties;
    }

    @Test
    @DisplayName("Distinct positions are accepted")
    void validate_distinctPositions_returnsNoViolations() {
        // Act and Assert
        assertTrue(violatedProperties(List.of(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO))
                .isEmpty());
    }

    @Test
    @DisplayName("An empty list is accepted, since it clears the positions")
    void validate_emptyList_returnsNoViolations() {
        // Act and Assert
        assertTrue(violatedProperties(List.of()).isEmpty());
    }

    @Test
    @DisplayName("Every position of the list at once is accepted")
    void validate_everyPosition_returnsNoViolations() {
        // Act and Assert
        assertTrue(violatedProperties(Arrays.asList(OrganizationMemberPosition.values())).isEmpty());
    }

    @Test
    @DisplayName("A missing list is refused, so it never clears the positions by accident")
    void validate_nullList_returnsPositionsViolation() {
        // Act and Assert
        assertEquals(Set.of("positions"), violatedProperties(null));
    }

    @Test
    @DisplayName("A repeated position is refused")
    void validate_repeatedPosition_returnsPositionsViolation() {
        // Act and Assert
        assertEquals(Set.of("positions"),
                violatedProperties(List.of(OrganizationMemberPosition.CISO, OrganizationMemberPosition.CISO)));
    }

    @Test
    @DisplayName("A null position in the list is refused")
    void validate_nullPosition_returnsElementViolation() {
        // Arrange
        List<OrganizationMemberPosition> positions = new ArrayList<>();
        positions.add(null);

        // Act
        Set<String> properties = violatedProperties(positions);

        // Assert
        assertEquals(1, properties.size());
        assertTrue(properties.iterator().next().startsWith("positions["));
    }
}
