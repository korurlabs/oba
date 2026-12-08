package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;

/**
 * Purpose:
 * One drill with its scenario, risk and playbook keys, objectives with their control keys, the assignee and reviewer
 * with their names, the schedule, its last editor and the version an update sends back.
 *
 * Bigger picture:
 * Returned by the read of one drill and by every write, so the screen needs no second read after a save.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id                 the drill ID
 * @param key                the key, such as KDRL-01
 * @param number             the number the key is built from
 * @param title              the title
 * @param type               the kind of exercise
 * @param scenario           the scenario in Markdown
 * @param riskId             the risk the drill tests
 * @param riskKey            the key of that risk
 * @param playbookId         the playbook the drill exercises
 * @param playbookKey        the key of that playbook
 * @param objectives         the objectives in order, each with its control key
 * @param assigneeId         the agent that executes a run
 * @param assigneeFirstName  the first name of that agent, or null
 * @param assigneeLastName   the last name of that agent, or null
 * @param reviewerId         the person who follows a run
 * @param reviewerFirstName  the first name of that person, or null
 * @param reviewerLastName   the last name of that person, or null
 * @param intervalMonths     the months between drills, or null
 * @param nextDueOn          the day the next run is due, or null
 * @param overdue            whether the next due day is before today in UTC
 * @param updatedById        the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName  the last name of the last editor, or null
 * @param createdAt          when the drill was created
 * @param updatedAt          when the drill was last changed
 * @param version            the version to send with the next update
 */
@Schema(description = "Drill detail response")
public record ComplianceDrillDetailResponse(

        // The drill ID.
        @Schema(description = "Drill id", example = "9c0d1e2f-3a4b-4c5d-8e6f-7a8b9c0d1e2f")
        UUID id,

        // The drill key, such as KDRL-01.
        @Schema(description = "Key, unique in the organization and never reused", example = "KDRL-01")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "1")
        int number,

        // The drill title.
        @Schema(description = "Title", example = "Restore the production database")
        String title,

        // The kind of exercise.
        @Schema(description = "Kind of exercise", example = "BACKUP_RESTORE")
        ComplianceDrillType type,

        // The scenario in Markdown.
        @Schema(description = "Scenario, Markdown",
                example = "The production database is lost; restore the latest backup to a scratch server.")
        String scenario,

        // The risk the drill tests.
        @Schema(description = "Risk the drill tests", example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID riskId,

        // The key of the risk.
        @Schema(description = "Key of the risk", nullable = true, example = "KRSK-04")
        String riskKey,

        // The playbook the drill exercises.
        @Schema(description = "Playbook the drill exercises", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID playbookId,

        // The key of the playbook.
        @Schema(description = "Key of the playbook", nullable = true, example = "KPBK-01")
        String playbookKey,

        // The objectives in order; never empty.
        @Schema(description = "Objectives in order, each with the key of its control")
        List<ComplianceDrillObjectiveResponse> objectives,

        // The agent that executes a run.
        @Schema(description = "Agent that executes a run", example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
        UUID assigneeId,

        // The first name of the agent, or null.
        @Schema(description = "First name of the agent", nullable = true, example = "Kaya")
        String assigneeFirstName,

        // The last name of the agent, or null.
        @Schema(description = "Last name of the agent", nullable = true, example = "Agent")
        String assigneeLastName,

        // The person who follows a run.
        @Schema(description = "Person who follows a run", example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID reviewerId,

        // The first name of the reviewer, or null.
        @Schema(description = "First name of the reviewer", nullable = true, example = "Ada")
        String reviewerFirstName,

        // The last name of the reviewer, or null.
        @Schema(description = "Last name of the reviewer", nullable = true, example = "Lovelace")
        String reviewerLastName,

        // The months between drills, or null.
        @Schema(description = "Months between drills; null for a one-off drill", nullable = true, example = "6")
        Integer intervalMonths,

        // The day the next run is due, or null.
        @Schema(description = "Date-only day the next run is due; null when none is planned", nullable = true,
                example = "2027-03-01")
        LocalDate nextDueOn,

        // Whether the next run is late.
        @Schema(description = "True when the next due day is before today (UTC)", example = "false")
        boolean overdue,

        // The ID of the last editor, or null.
        @Schema(description = "User id of the member who last saved it", nullable = true,
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID updatedById,

        // The first name of the last editor, or null.
        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        // The last name of the last editor, or null.
        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        // When the drill was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-08T08:15:00Z")
        Instant createdAt,

        // When the drill was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-08T09:02:00Z")
        Instant updatedAt,

        // The optimistic locking counter the client sends back with its next update.
        @Schema(description = "Version to send with the next change", example = "3")
        long version
) {
}
