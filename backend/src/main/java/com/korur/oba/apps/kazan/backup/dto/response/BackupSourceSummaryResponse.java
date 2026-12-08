package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Returns a backup source as another response embeds it: its id and name.
 *
 * Bigger picture:
 * Following a vault answers with the sources it added, enough to name them and open each one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id   the source ID
 * @param name the display name of the source
 */
@Schema(description = "Linked backup source")
public record BackupSourceSummaryResponse(

        @Schema(description = "Backup source id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        @Schema(description = "Display name, unique in the organization", example = "prodfiles")
        String name
) {
}
