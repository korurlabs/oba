package com.korur.oba.apps.kazan.playbook.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One row of the playbook list: key, title and how many runbooks the playbook combines.
 *
 * Bigger picture:
 * The list shows no entries, so it needs no runbook reads; the detail carries them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param id           the playbook ID
 * @param key          the key, such as KPBK-01
 * @param number       the number the key is built from
 * @param title        the title
 * @param runbookCount how many runbooks the playbook combines
 * @param updatedAt    when the playbook was last changed
 */
@Schema(description = "Playbook list response")
public record PlaybookListResponse(

        // The playbook ID.
        @Schema(description = "Playbook id", example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID id,

        // The playbook key, such as KPBK-01.
        @Schema(description = "Key, unique in the organization and never reused", example = "KPBK-01")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "1")
        int number,

        // The playbook title.
        @Schema(description = "Title", example = "Production database outage")
        String title,

        // How many runbooks the playbook combines, 1 to 20.
        @Schema(description = "Number of runbooks", example = "3")
        int runbookCount,

        // When the playbook was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-09T09:02:00Z")
        Instant updatedAt
) {
}
