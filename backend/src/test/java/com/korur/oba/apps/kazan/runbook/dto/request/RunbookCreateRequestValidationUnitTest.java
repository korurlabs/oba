package com.korur.oba.apps.kazan.runbook.dto.request;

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
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Pins the shape a runbook create request must have: a title, between one and fifty steps, and in each step a
 * title, instructions and an expected outcome, with an optional command that is not blank when sent.
 *
 * Bigger picture:
 * A runbook is followed step by step during an incident, so a step without instructions or a result to check would
 * leave the responder guessing. These rules answer 422 before the service runs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Shape of a runbook create request")
class RunbookCreateRequestValidationUnitTest {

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

    private static RunbookStepRequest aCompleteStep() {
        return new RunbookStepRequest("Isolate", "Cut the host off", null, "Host offline");
    }

    private static List<RunbookStepRequest> stepsOfCount(int count) {
        List<RunbookStepRequest> steps = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            steps.add(aCompleteStep());
        }
        return steps;
    }

    private static Set<String> refusedFields(RunbookCreateRequest request) {
        Set<ConstraintViolation<RunbookCreateRequest>> violations = validator.validate(request);
        Set<String> fields = new HashSet<>();
        for (ConstraintViolation<RunbookCreateRequest> violation : violations) {
            fields.add(violation.getPropertyPath().toString());
        }
        return fields;
    }

    @Test
    @DisplayName("A title and one complete step without a command is accepted")
    void titleAndOneStep_isAccepted() {
        // Arrange: the smallest complete runbook.
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null,
                stepsOfCount(1), new ArrayList<>(), new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: nothing is refused.
        assertThat(fields).isEmpty();
    }

    @Test
    @DisplayName("A blank title is refused")
    void blankTitle_isRefused() {
        // Arrange: the title is only spaces.
        RunbookCreateRequest request = new RunbookCreateRequest("   ", null, stepsOfCount(1),
                new ArrayList<>(), new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the title is refused.
        assertThat(fields).containsExactly("title");
    }

    @Test
    @DisplayName("A runbook without steps is refused")
    void noSteps_isRefused() {
        // Arrange: an empty step list.
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null,
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the steps are refused.
        assertThat(fields).containsExactly("steps");
    }

    @Test
    @DisplayName("A missing step list is refused")
    void missingSteps_isRefused() {
        // Arrange: the steps are not sent.
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, null,
                new ArrayList<>(), new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the steps are refused.
        assertThat(fields).containsExactly("steps");
    }

    @Test
    @DisplayName("Fifty steps are accepted and fifty-one are refused")
    void fiftyOneSteps_isRefused() {
        // Arrange: one request at the limit and one past it.
        RunbookCreateRequest atTheLimit = new RunbookCreateRequest("Ransomware", null,
                stepsOfCount(50), new ArrayList<>(), new ArrayList<>());
        RunbookCreateRequest pastTheLimit = new RunbookCreateRequest("Ransomware", null,
                stepsOfCount(51), new ArrayList<>(), new ArrayList<>());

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
        List<RunbookStepRequest> steps = new ArrayList<>();
        steps.add(new RunbookStepRequest(" ", "", null, null));
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, steps,
                new ArrayList<>(), new ArrayList<>());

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
        List<RunbookStepRequest> steps = new ArrayList<>();
        steps.add(new RunbookStepRequest("Isolate", "Cut the host off", "   ", "Host offline"));
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, steps,
                new ArrayList<>(), new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the command is refused.
        assertThat(fields).containsExactly("steps[0].command");
    }

    @Test
    @DisplayName("A null entry in the steps is refused")
    void nullStep_isRefused() {
        // Arrange: the step list holds a null.
        List<RunbookStepRequest> steps = new ArrayList<>();
        steps.add(null);
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, steps,
                new ArrayList<>(), new ArrayList<>());

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: the entry is refused.
        assertThat(fields).containsExactly("steps[0].<list element>");
    }

    /**
     * A missing control list is refused: an empty list is how a client links none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A missing control list or asset list is refused")
    void missingLinkLists_areRefused() {
        // Arrange: neither list is sent.
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, stepsOfCount(1), null, null);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: both lists are refused.
        assertThat(fields).containsExactlyInAnyOrder("controlIds", "assetIds");
    }

    /**
     * More than fifty controls or assets are refused, which bounds the link check to one small query each.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("Fifty-one controls or fifty-one assets are refused")
    void fiftyOneLinks_areRefused() {
        // Arrange: both lists hold one ID over the limit.
        List<UUID> tooManyIds = new ArrayList<>();
        for (int index = 0; index < 51; index++) {
            tooManyIds.add(UUID.randomUUID());
        }
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, stepsOfCount(1), tooManyIds,
                tooManyIds);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: both lists are refused.
        assertThat(fields).containsExactlyInAnyOrder("controlIds", "assetIds");
    }

    /**
     * A null ID inside a list is refused on its element.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @Test
    @DisplayName("A null control ID or asset ID is refused")
    void nullLinkId_isRefused() {
        // Arrange: each list holds one null ID.
        List<UUID> idsWithNull = new ArrayList<>();
        idsWithNull.add(null);
        RunbookCreateRequest request = new RunbookCreateRequest("Ransomware", null, stepsOfCount(1), idsWithNull,
                idsWithNull);

        // Act: the request is checked.
        Set<String> fields = refusedFields(request);

        // Assert: both elements are refused.
        assertThat(fields).containsExactlyInAnyOrder("controlIds[0].<list element>", "assetIds[0].<list element>");
    }
}
