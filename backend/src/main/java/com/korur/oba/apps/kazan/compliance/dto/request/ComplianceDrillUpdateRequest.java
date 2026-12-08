package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;

/**
 * Purpose:
 * The full new state of a drill, with the version the client read.
 *
 * Bigger picture:
 * Bound by the drill update endpoint. A full update: the fields carry the rules of a create, a null interval or due
 * date clears it, and the objectives replace the stored list. A stale version is refused with 409. Runs already
 * started keep their own copy of the objectives, assignee and reviewer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param title          the title, stored stripped
 * @param type           the kind of exercise
 * @param scenario       the scenario in Markdown, stored stripped
 * @param riskId         the risk of the organization the drill tests
 * @param playbookId     the playbook of the organization the drill exercises
 * @param objectives     the objectives in order, 1 to 20
 * @param assigneeId     the agent that executes a run
 * @param reviewerId     the person who follows a run
 * @param intervalMonths the months between drills, or null
 * @param nextDueOn      the day the next run is due, or null
 * @param version        the version the client read
 */
@Schema(description = "Drill update request")
public record ComplianceDrillUpdateRequest(

        // Short name of the drill; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Restore the production database")
        @NotBlank(message = ComplianceDrillConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceDrillConstant.TITLE_MAX_LENGTH, message = ComplianceDrillConstant.TITLE_SIZE_MESSAGE)
        String title,

        // Kind of exercise.
        @Schema(description = "Kind of exercise", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "BACKUP_RESTORE")
        @NotNull(message = ComplianceDrillConstant.TYPE_REQUIRED_MESSAGE)
        ComplianceDrillType type,

        // The situation the drill rehearses, Markdown; stored stripped.
        @Schema(description = "Scenario, Markdown", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "The production database is lost; restore the latest backup to a scratch server.")
        @NotBlank(message = ComplianceDrillConstant.SCENARIO_REQUIRED_MESSAGE)
        @Size(max = ComplianceDrillConstant.SCENARIO_MAX_LENGTH,
                message = ComplianceDrillConstant.SCENARIO_SIZE_MESSAGE)
        String scenario,

        // The risk the drill tests; another organization's or a deleted risk is refused with 422.
        @Schema(description = "Risk of the organization the drill tests", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        @NotNull(message = ComplianceDrillConstant.RISK_REQUIRED_MESSAGE)
        UUID riskId,

        // The playbook the drill exercises; another organization's or a deleted playbook is refused with 422.
        @Schema(description = "Playbook of the organization the drill exercises",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        @NotNull(message = ComplianceDrillConstant.PLAYBOOK_REQUIRED_MESSAGE)
        UUID playbookId,

        // The objectives in order; each is validated as a whole, so a blank description is refused with 422.
        @Schema(description = "Objectives a run must show, 1 to 20, each with the control it proves",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = ComplianceDrillConstant.OBJECTIVES_REQUIRED_MESSAGE)
        @Size(min = ComplianceDrillConstant.OBJECTIVES_MIN_SIZE, max = ComplianceDrillConstant.OBJECTIVES_MAX_SIZE,
                message = ComplianceDrillConstant.OBJECTIVES_SIZE_MESSAGE)
        List<@NotNull(message = ComplianceDrillConstant.OBJECTIVE_REQUIRED_MESSAGE) @Valid ComplianceDrillObjective>
                objectives,

        // The agent that executes a run; one its routine cannot fire is refused with 422.
        @Schema(description = "Agent of the organization that executes a run",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        @NotNull(message = ComplianceDrillConstant.ASSIGNEE_REQUIRED_MESSAGE)
        UUID assigneeId,

        // The person who follows a run; one who is no active person member is refused with 422.
        @Schema(description = "Person, an active member of the organization, who follows a run",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        @NotNull(message = ComplianceDrillConstant.REVIEWER_REQUIRED_MESSAGE)
        UUID reviewerId,

        // Months between drills, or null for a one-off drill.
        @Schema(description = "Months between drills, 1 to 36; null for a one-off drill", nullable = true,
                example = "6")
        @Min(value = ComplianceDrillConstant.INTERVAL_MONTHS_MIN,
                message = ComplianceDrillConstant.INTERVAL_MONTHS_RANGE_MESSAGE)
        @Max(value = ComplianceDrillConstant.INTERVAL_MONTHS_MAX,
                message = ComplianceDrillConstant.INTERVAL_MONTHS_RANGE_MESSAGE)
        Integer intervalMonths,

        // The day the next run is due, or null.
        @Schema(description = "Date-only day the next run is due; null when none is planned", nullable = true,
                example = "2027-03-01")
        LocalDate nextDueOn,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The drill version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
