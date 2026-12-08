package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;

/**
 * Purpose:
 * One row of the drill register: key, title, type, the risk and playbook keys, and the schedule with its overdue
 * state.
 *
 * Bigger picture:
 * The list shows no scenario and no objectives, so a long drill does not weigh on the list; the detail carries them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id             the drill ID
 * @param key            the key, such as KDRL-01
 * @param number         the number the key is built from
 * @param title          the title
 * @param type           the kind of exercise
 * @param riskId         the risk the drill tests
 * @param riskKey        the key of that risk
 * @param playbookId     the playbook the drill exercises
 * @param playbookKey    the key of that playbook
 * @param intervalMonths the months between drills, or null
 * @param nextDueOn      the day the next run is due, or null
 * @param overdue        whether the next due day is before today in UTC
 * @param updatedAt      when the drill was last changed
 */
@Schema(description = "Drill list response")
public record ComplianceDrillListResponse(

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

        // The risk the drill tests.
        @Schema(description = "Risk the drill tests", example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID riskId,

        // The key of the risk; null only when the risk is no longer a live risk of the organization.
        @Schema(description = "Key of the risk", nullable = true, example = "KRSK-04")
        String riskKey,

        // The playbook the drill exercises.
        @Schema(description = "Playbook the drill exercises", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID playbookId,

        // The key of the playbook; null only when the playbook is no longer a live playbook of the organization.
        @Schema(description = "Key of the playbook", nullable = true, example = "KPBK-01")
        String playbookKey,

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

        // When the drill was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-08T09:02:00Z")
        Instant updatedAt
) {
}
