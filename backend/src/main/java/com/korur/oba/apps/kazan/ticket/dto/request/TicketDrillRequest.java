package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;

/**
 * The drill details of a DRILL ticket in a create or update request: the kind of exercise, the playbook it
 * follows and how often it repeats. Sent only with type DRILL.
 *
 * @param type           the kind of exercise
 * @param playbookId     the playbook whose steps the drill performs, a live playbook of the organization
 * @param intervalMonths months from completion to the next drill, or null for a one-off drill
 */
@Schema(description = "Drill details of a DRILL ticket")
public record TicketDrillRequest(

        // The kind of exercise, shown in the drill register.
        @Schema(description = "Drill type: CHAOS_ENGINEERING, BACKUP_RESTORE, DISASTER_RECOVERY or SECURITY_INCIDENT",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "BACKUP_RESTORE")
        @NotNull(message = TicketConstant.DRILL_TYPE_REQUIRED_MESSAGE)
        TicketDrillType type,

        // The playbook the drill follows; its steps are added to the description when the ticket is created.
        @Schema(description = "Playbook id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
        @NotNull(message = TicketConstant.DRILL_PLAYBOOK_REQUIRED_MESSAGE)
        UUID playbookId,

        // Months from completion to the next drill ticket; null for a one-off drill.
        @Schema(description = "Months from completion to the next drill, 1 to 36; null for a one-off drill",
                nullable = true, example = "6")
        @Min(value = TicketConstant.DRILL_INTERVAL_MONTHS_MIN, message = TicketConstant.DRILL_INTERVAL_MONTHS_MESSAGE)
        @Max(value = TicketConstant.DRILL_INTERVAL_MONTHS_MAX, message = TicketConstant.DRILL_INTERVAL_MONTHS_MESSAGE)
        Integer intervalMonths
) {
}
