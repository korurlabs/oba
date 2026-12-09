package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;

/**
 * The drill details of a DRILL ticket in its detail, with the runbook and the neighbouring tickets of its
 * series named, so the detail can link to them.
 *
 * @param type              the kind of exercise
 * @param runbookId         the runbook the drill follows
 * @param runbookKey        the runbook key, or null when the runbook was deleted
 * @param runbookTitle      the runbook title, or null when the runbook was deleted
 * @param intervalMonths    months from completion to the next drill, or null for a one-off drill
 * @param previousTicketId  the drill ticket whose completion opened this one, or null
 * @param previousTicketKey the previous ticket's key, or null when there is none or it was deleted
 * @param nextTicketId      the live drill ticket this one's completion opened, or null
 * @param nextTicketKey     the next ticket's key, or null
 */
@Schema(description = "Drill details of a DRILL ticket")
public record TicketDrillResponse(

        @Schema(description = "Drill type", example = "BACKUP_RESTORE")
        TicketDrillType type,

        @Schema(description = "Runbook id", example = "6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
        UUID runbookId,

        @Schema(description = "Runbook key; null when the runbook was deleted", nullable = true, example = "KRBK-03")
        String runbookKey,

        @Schema(description = "Runbook title; null when the runbook was deleted", nullable = true,
                example = "Backup restore")
        String runbookTitle,

        @Schema(description = "Months from completion to the next drill; null for a one-off drill", nullable = true,
                example = "6")
        Integer intervalMonths,

        @Schema(description = "Drill ticket whose completion opened this one", nullable = true,
                example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID previousTicketId,

        @Schema(description = "Key of the previous drill ticket", nullable = true, example = "OPS-41")
        String previousTicketKey,

        @Schema(description = "Drill ticket this one's completion opened", nullable = true,
                example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID nextTicketId,

        @Schema(description = "Key of the next drill ticket", nullable = true, example = "OPS-87")
        String nextTicketKey
) {
}
