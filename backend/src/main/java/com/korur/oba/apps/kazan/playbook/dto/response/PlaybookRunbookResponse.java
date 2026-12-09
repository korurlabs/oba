package com.korur.oba.apps.kazan.playbook.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One stored entry of a playbook, as the detail returns it: the runbook with its key and title, and the condition.
 *
 * Bigger picture:
 * Carries the fields of an entry request plus the entry ID and the runbook's key and title, so a screen shows which
 * runbook an entry runs without a second read, and a client that sends the entries back in an update keeps the same
 * shape. The ID is that of the stored row: an update replaces the list as a whole and does not read entry IDs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param id           the entry ID
 * @param runbookId    the runbook the entry runs
 * @param runbookKey   the runbook's key, such as KRBK-02
 * @param runbookTitle the runbook's title
 * @param condition    when the agent runs it, plain text
 */
@Schema(description = "A runbook of a playbook with the condition that says when to run it")
public record PlaybookRunbookResponse(

        // The entry ID.
        @Schema(description = "Entry id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        // The runbook the entry runs.
        @Schema(description = "Runbook id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID runbookId,

        // The runbook's key.
        @Schema(description = "Runbook key", example = "KRBK-02")
        String runbookKey,

        // The runbook's title.
        @Schema(description = "Runbook title", example = "Fail over the production database")
        String runbookTitle,

        // When the agent runs the runbook.
        @Schema(description = "When to run this runbook, plain text",
                example = "If the production database does not answer health checks")
        String condition
) {
}
