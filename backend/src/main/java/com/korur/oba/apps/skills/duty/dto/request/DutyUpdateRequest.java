package com.korur.oba.apps.skills.duty.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.constant.DutyConstant;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Carries the full new state of a duty, with the version the client read, and refuses missing or malformed values.
 *
 * Bigger picture:
 * The goal reaches an agent as instructions, so the name and the goal hold nothing a reader cannot see. The status,
 * the approver and the organization are left out, because a client may not choose them with a change.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@Schema(description = "Duty update request")
public record DutyUpdateRequest(

        @Schema(description = "Name, stored without spaces around it", requiredMode = Schema.RequiredMode.REQUIRED, example = "Sample duty")
        @NotBlank(message = DutyConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = DutyConstant.NAME_MAX_LENGTH, message = DutyConstant.NAME_SIZE_MESSAGE)
        @Pattern(regexp = CommonConstant.VISIBLE_TEXT_PATTERN, message = DutyConstant.VISIBLE_TEXT_MESSAGE)
        @Pattern(regexp = DutyConstant.CONTENT_PATTERN, message = DutyConstant.NAME_REQUIRED_MESSAGE)
        String name,

        @Schema(description = "What the agent must achieve, stored without spaces around it", requiredMode = Schema.RequiredMode.REQUIRED, example = "Sample goal")
        @NotBlank(message = DutyConstant.GOAL_REQUIRED_MESSAGE)
        @Size(max = DutyConstant.GOAL_MAX_LENGTH, message = DutyConstant.GOAL_SIZE_MESSAGE)
        @Pattern(regexp = CommonConstant.VISIBLE_TEXT_PATTERN, message = DutyConstant.VISIBLE_TEXT_MESSAGE)
        @Pattern(regexp = DutyConstant.CONTENT_PATTERN, message = DutyConstant.GOAL_REQUIRED_MESSAGE)
        String goal,

        @Schema(description = "Name of the workflow a run follows", requiredMode = Schema.RequiredMode.REQUIRED, example = "sample-workflow")
        @NotBlank(message = DutyConstant.WORKFLOW_NAME_REQUIRED_MESSAGE)
        @Pattern(regexp = DutyConstant.WORKFLOW_NAME_PATTERN, message = DutyConstant.WORKFLOW_NAME_PATTERN_MESSAGE)
        String workflowName,

        @Schema(description = "Most runs the duty may start in one day, 1 to 10", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
        @Min(value = DutyConstant.RUNS_PER_DAY_MIN, message = DutyConstant.RUNS_PER_DAY_MESSAGE)
        @Max(value = DutyConstant.RUNS_PER_DAY_MAX, message = DutyConstant.RUNS_PER_DAY_MESSAGE)
        int maxRunsPerDay,

        @Schema(description = "Most plan runs of tickets the duty may start in one week, 0 to 20; 0 lets it start none", requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        @Min(value = DutyConstant.TICKET_STARTS_PER_WEEK_MIN, message = DutyConstant.TICKET_STARTS_PER_WEEK_MESSAGE)
        @Max(value = DutyConstant.TICKET_STARTS_PER_WEEK_MAX, message = DutyConstant.TICKET_STARTS_PER_WEEK_MESSAGE)
        int maxTicketStartsPerWeek,

        @Schema(description = "Agent that does the runs", requiredMode = Schema.RequiredMode.REQUIRED, example = "8a1d3c5e-2b4f-4e6a-9c7d-1f2e3a4b5c6d")
        @NotNull(message = DutyConstant.AGENT_REQUIRED_MESSAGE)
        UUID agentUserId,

        @Schema(description = "Person who is told when the duty needs attention", requiredMode = Schema.RequiredMode.REQUIRED, example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        @NotNull(message = DutyConstant.NAMED_USER_REQUIRED_MESSAGE)
        UUID namedUserId,

        @Schema(description = "Repository the runs work in", requiredMode = Schema.RequiredMode.REQUIRED, example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        @NotNull(message = DutyConstant.REPOSITORY_REQUIRED_MESSAGE)
        UUID repositoryId,

        @Schema(description = "Time of day the duty is due, once a day, HH:mm in UTC", requiredMode = Schema.RequiredMode.REQUIRED, example = "06:30")
        @NotBlank(message = DutyConstant.START_TIME_REQUIRED_MESSAGE)
        @Pattern(regexp = DutyConstant.START_TIME_PATTERN, message = DutyConstant.START_TIME_PATTERN_MESSAGE)
        String startTime,

        @Schema(description = "Version of the duty the change is based on", requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
