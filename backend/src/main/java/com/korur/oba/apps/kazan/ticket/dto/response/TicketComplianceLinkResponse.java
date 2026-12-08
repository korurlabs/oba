package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * A compliance risk or control linked to a DRILL ticket, with enough to show it and open it.
 *
 * @param id    the risk or control ID
 * @param key   the risk or control key, such as KRSK-07 or KCTL-52
 * @param title the risk title or the control name
 */
@Schema(description = "Risk or control linked to a drill ticket")
public record TicketComplianceLinkResponse(

        @Schema(description = "Risk or control id", example = "4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a")
        UUID id,

        @Schema(description = "Risk or control key", example = "KCTL-52")
        String key,

        @Schema(description = "Risk title or control name", example = "Database backups are restored every half year")
        String title
) {
}
