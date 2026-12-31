package com.korur.oba.apps.skills.duty.dto.request;

// 1. Framework-level

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.constant.DutyConstant;

/**
 * Purpose:
 * Proves which values a change of a duty may carry, and that every other value is refused on its own field.
 *
 * Bigger picture:
 * The service does not repeat these rules, so a gap here would let a wrong time or a goal nobody can read be stored.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@DisplayName("Checking the fields of a duty change")
class DutyUpdateRequestValidationUnitTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    // A complete, valid change in which one field has the given value.
    private DutyUpdateRequest aDutyChangeWith(String field, Object value) {
        Map<String, Object> values = new HashMap<>();
        values.put("name", "Sample duty");
        values.put("goal", "Sample goal");
        values.put("workflowName", "sample-workflow");
        values.put("maxRunsPerDay", 1);
        values.put("maxTicketStartsPerWeek", 1);
        values.put("agentUserId", UUID.randomUUID());
        values.put("namedUserId", UUID.randomUUID());
        values.put("repositoryId", UUID.randomUUID());
        values.put("startTime", "06:30");
        values.put(field, value);
        return new DutyUpdateRequest((String) values.get("name"), (String) values.get("goal"),
                (String) values.get("workflowName"), (int) values.get("maxRunsPerDay"),
                (int) values.get("maxTicketStartsPerWeek"),
                (UUID) values.get("agentUserId"), (UUID) values.get("namedUserId"),
                (UUID) values.get("repositoryId"), (String) values.get("startTime"), 3L);
    }

    // Every refusal of the change as "field: message", each once.
    private Set<String> refusalsFor(DutyUpdateRequest request) {
        Set<String> refusals = new HashSet<>();
        for (ConstraintViolation<DutyUpdateRequest> violation : validator.validate(request)) {
            refusals.add(violation.getPropertyPath() + ": " + violation.getMessage());
        }
        return refusals;
    }

    private static List<Arguments> allowedValues() {
        return List.of(
                Arguments.of("goal of one line", "goal", "Sample goal"),
                Arguments.of("goal of several lines", "goal", "First line\n\n\tSecond line\r\nThird line"),
                Arguments.of("longest name", "name", "a".repeat(120)),
                Arguments.of("longest goal", "goal", "a".repeat(4000)),
                Arguments.of("longest workflow name", "workflowName", "a".repeat(64)),
                Arguments.of("most runs per day", "maxRunsPerDay", 10),
                Arguments.of("no ticket starts per week", "maxTicketStartsPerWeek", 0),
                Arguments.of("most ticket starts per week", "maxTicketStartsPerWeek", 20),
                Arguments.of("first minute of the day", "startTime", "00:00"),
                Arguments.of("last minute of the day", "startTime", "23:59"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allowedValues")
    @DisplayName("A complete change passes, up to the limit of each field")
    void allowedValue_passes(String situation, String field, Object value) {
        // Arrange: a complete change with the allowed value.
        DutyUpdateRequest request = aDutyChangeWith(field, value);

        // Act: the fields are checked.
        Set<String> refusals = refusalsFor(request);

        // Assert: nothing is refused.
        assertThat(refusals).isEmpty();
    }

    private static List<Arguments> refusedValues() {
        return List.of(
                Arguments.of("missing name", "name", null, DutyConstant.NAME_REQUIRED_MESSAGE),
                Arguments.of("blank name", "name", "  ", DutyConstant.NAME_REQUIRED_MESSAGE),
                Arguments.of("name of only em spaces", "name", "\u2003\u2003", DutyConstant.NAME_REQUIRED_MESSAGE),
                Arguments.of("name of only no-break spaces", "name", "\u00A0", DutyConstant.NAME_REQUIRED_MESSAGE),
                Arguments.of("name one character too long", "name", "a".repeat(121), DutyConstant.NAME_SIZE_MESSAGE),
                Arguments.of("name with an invisible character", "name", "Sample\u200Bduty", DutyConstant.VISIBLE_TEXT_MESSAGE),
                Arguments.of("missing goal", "goal", null, DutyConstant.GOAL_REQUIRED_MESSAGE),
                Arguments.of("blank goal", "goal", " \n ", DutyConstant.GOAL_REQUIRED_MESSAGE),
                Arguments.of("goal of only em spaces", "goal", "\u2003\u2003", DutyConstant.GOAL_REQUIRED_MESSAGE),
                Arguments.of("goal of only no-break spaces", "goal", "\u00A0", DutyConstant.GOAL_REQUIRED_MESSAGE),
                Arguments.of("goal one character too long", "goal", "a".repeat(4001), DutyConstant.GOAL_SIZE_MESSAGE),
                Arguments.of("goal with an invisible character", "goal", "Sample\u200Bgoal", DutyConstant.VISIBLE_TEXT_MESSAGE),
                Arguments.of("missing workflow name", "workflowName", null, DutyConstant.WORKFLOW_NAME_REQUIRED_MESSAGE),
                Arguments.of("workflow name with an upper-case letter", "workflowName", "Sample", DutyConstant.WORKFLOW_NAME_PATTERN_MESSAGE),
                Arguments.of("workflow name with a slash", "workflowName", "sample/workflow", DutyConstant.WORKFLOW_NAME_PATTERN_MESSAGE),
                Arguments.of("workflow name with a leading hyphen", "workflowName", "-sample", DutyConstant.WORKFLOW_NAME_PATTERN_MESSAGE),
                Arguments.of("workflow name of 65 characters", "workflowName", "a".repeat(65), DutyConstant.WORKFLOW_NAME_PATTERN_MESSAGE),
                Arguments.of("no runs per day", "maxRunsPerDay", 0, DutyConstant.RUNS_PER_DAY_MESSAGE),
                Arguments.of("eleven runs per day", "maxRunsPerDay", 11, DutyConstant.RUNS_PER_DAY_MESSAGE),
                Arguments.of("minus one ticket starts per week", "maxTicketStartsPerWeek", -1, DutyConstant.TICKET_STARTS_PER_WEEK_MESSAGE),
                Arguments.of("twenty-one ticket starts per week", "maxTicketStartsPerWeek", 21, DutyConstant.TICKET_STARTS_PER_WEEK_MESSAGE),
                Arguments.of("missing agent", "agentUserId", null, DutyConstant.AGENT_REQUIRED_MESSAGE),
                Arguments.of("missing named person", "namedUserId", null, DutyConstant.NAMED_USER_REQUIRED_MESSAGE),
                Arguments.of("missing repository", "repositoryId", null, DutyConstant.REPOSITORY_REQUIRED_MESSAGE),
                Arguments.of("missing start time", "startTime", null, DutyConstant.START_TIME_REQUIRED_MESSAGE),
                Arguments.of("start time 25:00", "startTime", "25:00", DutyConstant.START_TIME_PATTERN_MESSAGE),
                Arguments.of("start time 24:00", "startTime", "24:00", DutyConstant.START_TIME_PATTERN_MESSAGE),
                Arguments.of("start time without a leading zero", "startTime", "6:30", DutyConstant.START_TIME_PATTERN_MESSAGE),
                Arguments.of("start time with seconds", "startTime", "06:30:15", DutyConstant.START_TIME_PATTERN_MESSAGE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedValues")
    @DisplayName("A value that breaks a rule is refused on its own field, with the message of that rule")
    void valueThatBreaksARule_isRefusedOnItsField(String situation, String field, Object value, String message) {
        // Arrange: a change that is complete except for the wrong value.
        DutyUpdateRequest request = aDutyChangeWith(field, value);

        // Act: the fields are checked.
        Set<String> refusals = refusalsFor(request);

        // Assert: only that field is refused, for that reason.
        assertThat(refusals).containsExactly(field + ": " + message);
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"", "  "})
    @DisplayName("An empty or blank start time is reported as missing, next to the expected format")
    void blankStartTime_isRefusedAsMissingAndMalformed(String startTime) {
        // Arrange: a change that is complete except for the blank start time.
        DutyUpdateRequest request = aDutyChangeWith("startTime", startTime);

        // Act: the fields are checked.
        Set<String> refusals = refusalsFor(request);

        // Assert: the start time is refused for both reasons, and nothing else.
        assertThat(refusals).containsExactlyInAnyOrder("startTime: " + DutyConstant.START_TIME_REQUIRED_MESSAGE,
                "startTime: " + DutyConstant.START_TIME_PATTERN_MESSAGE);
    }
}
