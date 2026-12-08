package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.CompliancePlaybookStep;

/**
 * Purpose:
 * Pins the shape a playbook create request must have: a title, between one and fifty steps, and in each step a
 * title, instructions and an expected outcome, with an optional command that is not blank when sent.
 *
 * Bigger picture:
 * A playbook is followed step by step during an incident, so a step without instructions or a result to check would
 * leave the responder guessing. These rules answer 422 before the service runs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Shape of a playbook create request")
class CompliancePlaybookCreateRequestValidationUnitTest {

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

    private static CompliancePlaybookStep aCompleteStep() {
        return new CompliancePlaybookStep("Isolate", "Cut the host off", null, "Host offline");
    }

    private static List<CompliancePlaybookStep> stepsOfCount(int count) {
        List<CompliancePlaybookStep> steps = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            steps.add(aCompleteStep());
        }
        return steps;
    }

    private static Set<String> refusedFields(CompliancePlaybookCreateRequest request) {
        Set<ConstraintViolation<CompliancePlaybookCreateRequest>> violations = validator.validate(request);
        Set<String> fields = new HashSet<>();
        for (ConstraintViolation<CompliancePlaybookCreateRequest> violation : violations) {
            fields.add(violation.getPropertyPath().toString());
        }
        return fields;
    }

    @Test
    @DisplayName("A title and one complete step without a command is accepted")
    void titleAndOneStep_isAccepted() {
        // Arrange: the smallest complete playbook.
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Ransomware", null,
                stepsOfCount(1));

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: nothing is refused.
        assertThat(fields).isEmpty();
    }

    @Test
    @DisplayName("A blank title is refused")
    void blankTitle_isRefused() {
        // Arrange: the title is only spaces.
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("   ", null, stepsOfCount(1));

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the title is refused.
        assertThat(fields).containsExactly("title");
    }

    @Test
    @DisplayName("A playbook without steps is refused")
    void noSteps_isRefused() {
        // Arrange: an empty step list.
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Ransomware", null,
                new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the steps are refused.
        assertThat(fields).containsExactly("steps");
    }

    @Test
    @DisplayName("A missing step list is refused")
    void missingSteps_isRefused() {
        // Arrange: the steps are not sent.
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Ransomware", null, null);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the steps are refused.
        assertThat(fields).containsExactly("steps");
    }

    @Test
    @DisplayName("Fifty steps are accepted and fifty-one are refused")
    void fiftyOneSteps_isRefused() {
        // Arrange: one request at the limit and one past it.
        CompliancePlaybookCreateRequest atTheLimit = new CompliancePlaybookCreateRequest("Ransomware", null,
                stepsOfCount(50));
        CompliancePlaybookCreateRequest pastTheLimit = new CompliancePlaybookCreateRequest("Ransomware", null,
                stepsOfCount(51));

        // Act: both requests are checked.
        Set<String> fieldsAtTheLimit = refusedFields(atTheLimit);
        Set<String> fieldsPastTheLimit = refusedFields(pastTheLimit);

        // Assert: only the request past the limit is refused.
        assertThat(fieldsAtTheLimit).isEmpty();
        assertThat(fieldsPastTheLimit).containsExactly("steps");
    }

    @Test
    @DisplayName("A step without title, instructions or expected outcome is refused on each of them")
    void incompleteStep_isRefusedOnEachMissingText() {
        // Arrange: a step with blank required texts.
        List<CompliancePlaybookStep> steps = new ArrayList<>();
        steps.add(new CompliancePlaybookStep(" ", "", null, null));
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Ransomware", null, steps);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: each missing text of the step is named.
        assertThat(fields).containsExactlyInAnyOrder("steps[0].title", "steps[0].instructions",
                "steps[0].expectedOutcome");
    }

    @Test
    @DisplayName("A blank command is refused while a missing one is accepted")
    void blankCommand_isRefused() {
        // Arrange: a step whose command is only spaces.
        List<CompliancePlaybookStep> steps = new ArrayList<>();
        steps.add(new CompliancePlaybookStep("Isolate", "Cut the host off", "   ", "Host offline"));
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Ransomware", null, steps);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the command is refused.
        assertThat(fields).containsExactly("steps[0].command");
    }

    @Test
    @DisplayName("A null entry in the steps is refused")
    void nullStep_isRefused() {
        // Arrange: the step list holds a null.
        List<CompliancePlaybookStep> steps = new ArrayList<>();
        steps.add(null);
        CompliancePlaybookCreateRequest request = new CompliancePlaybookCreateRequest("Ransomware", null, steps);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the entry is refused.
        assertThat(fields).containsExactly("steps[0].<list element>");
    }
}
