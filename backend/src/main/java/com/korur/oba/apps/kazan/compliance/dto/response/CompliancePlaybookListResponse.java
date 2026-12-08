package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One row of the playbook list: key, title and how many steps the playbook has.
 *
 * Bigger picture:
 * The list shows no steps, so a long playbook does not weigh on the list; the detail carries them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id        the playbook ID
 * @param key       the key, such as KPBK-01
 * @param number    the number the key is built from
 * @param title     the title
 * @param stepCount how many steps the playbook has
 * @param updatedAt when the playbook was last changed
 */
@Schema(description = "Playbook list response")
public record CompliancePlaybookListResponse(

        // The playbook ID.
        @Schema(description = "Playbook id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID id,

        // The playbook key, such as KPBK-01.
        @Schema(description = "Key, unique in the organization and never reused", example = "KPBK-01")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "1")
        int number,

        // The playbook title.
        @Schema(description = "Title", example = "Restore production database to scratch")
        String title,

        // How many steps the playbook has, 1 to 50.
        @Schema(description = "Number of steps", example = "4")
        int stepCount,

        // When the playbook was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-08T09:02:00Z")
        Instant updatedAt
) {
}
