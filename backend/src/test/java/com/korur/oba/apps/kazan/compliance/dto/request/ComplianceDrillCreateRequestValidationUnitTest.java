package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;

/**
 * Purpose:
 * Pins the shape a drill create request must have: a title, a type, a scenario, a risk, a playbook, an assignee and
 * a reviewer, between one and twenty objectives each with a description and a control, and an interval of one to
 * thirty-six months when one is given.
 *
 * Bigger picture:
 * A drill without an objective proves no control, and an interval outside the range would schedule runs nobody
 * expects.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Shape of a drill create request")
class ComplianceDrillCreateRequestValidationUnitTest {

    // Builds the validator once for the class.
    private static ValidatorFactory factory;

    // Checks the request the way the controller's @Valid does.
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static List<ComplianceDrillObjective> objectivesOfCount(int count) {
        List<ComplianceDrillObjective> objectives = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            objectives.add(new ComplianceDrillObjective("Restore within an hour", UUID.randomUUID()));
        }
        return objectives;
    }

    private static ComplianceDrillCreateRequest aRequest(List<ComplianceDrillObjective> objectives,
                                                         Integer intervalMonths) {
        return new ComplianceDrillCreateRequest("Restore the ledger", ComplianceDrillType.BACKUP_RESTORE,
                "The ledger database is lost", UUID.randomUUID(), UUID.randomUUID(), objectives, UUID.randomUUID(),
                UUID.randomUUID(),
                intervalMonths, null);
    }

    private static Set<String> refusedFields(ComplianceDrillCreateRequest request) {
        Set<ConstraintViolation<ComplianceDrillCreateRequest>> violations = validator.validate(request);
        Set<String> fields = new HashSet<>();
        for (ConstraintViolation<ComplianceDrillCreateRequest> violation : violations) {
            fields.add(violation.getPropertyPath().toString());
        }
        return fields;
    }

    @Test
    @DisplayName("A complete drill with one objective and no schedule is accepted")
    void completeDrill_isAccepted() {
        // Arrange: the smallest complete drill.
        ComplianceDrillCreateRequest request = aRequest(objectivesOfCount(1), null);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: nothing is refused.
        assertThat(fields).isEmpty();
    }

    @Test
    @DisplayName("Twenty objectives and an interval of 1 or 36 months are accepted")
    void limits_areAccepted() {
        // Arrange: the largest objective list with each edge of the interval.
        ComplianceDrillCreateRequest shortest = aRequest(objectivesOfCount(20), 1);
        ComplianceDrillCreateRequest longest = aRequest(objectivesOfCount(20), 36);

        // Act and Assert: neither is refused.
        assertThat(refusedFields(shortest)).isEmpty();
        assertThat(refusedFields(longest)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 21})
    @DisplayName("No objective or more than twenty is refused on the objectives")
    void objectiveCountOutOfRange_isRefused(int count) {
        // Arrange: a drill with too few or too many objectives.
        ComplianceDrillCreateRequest request = aRequest(objectivesOfCount(count), null);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: only the objectives are refused.
        assertThat(fields).containsExactly("objectives");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 37})
    @DisplayName("An interval below one month or above thirty-six is refused")
    void intervalOutOfRange_isRefused(int months) {
        // Arrange: a drill repeating too often or too rarely.
        ComplianceDrillCreateRequest request = aRequest(objectivesOfCount(1), months);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: only the interval is refused.
        assertThat(fields).containsExactly("intervalMonths");
    }

    @Test
    @DisplayName("An objective with a blank description or no control is refused on that objective")
    void incompleteObjective_isRefused() {
        // Arrange: one objective without a description and one without a control.
        List<ComplianceDrillObjective> objectives = new ArrayList<>();
        objectives.add(new ComplianceDrillObjective("  ", UUID.randomUUID()));
        objectives.add(new ComplianceDrillObjective("Verify", null));
        ComplianceDrillCreateRequest request = aRequest(objectives, null);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: each objective is refused on its own field.
        assertThat(fields).containsExactlyInAnyOrder("objectives[0].description", "objectives[1].controlId");
    }

    @Test
    @DisplayName("A missing title, type, scenario, risk, playbook, assignee or reviewer is refused on each field")
    void missingRequiredFields_areRefused() {
        // Arrange: a request with only objectives.
        ComplianceDrillCreateRequest request = new ComplianceDrillCreateRequest(null, null, null, null, null,
                objectivesOfCount(1), null, null, null, null);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: every required field is named.
        assertThat(fields).containsExactlyInAnyOrder("title", "type", "scenario", "riskId", "playbookId", "assigneeId",
                "reviewerId");
    }
}
