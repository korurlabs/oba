package com.korur.oba.apps.kazan.playbook.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One runbook of a playbook, as the detail returns it: its ID, key and title.
 *
 * Bigger picture:
 * The detail lists the runbooks by runbook number, since the playbook keeps no order: the agent decides which apply
 * and their order. The ID is what a client sends back in runbookIds; the key and title let a screen show the runbook
 * without a second read. The agent reads each runbook's description and steps with its own read of the runbook.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param runbookId    the runbook ID
 * @param runbookKey   the runbook's key, such as KRBK-02
 * @param runbookTitle the runbook's title
 */
@Schema(description = "A runbook the agent may choose from")
public record PlaybookRunbookResponse(

        // The runbook ID.
        @Schema(description = "Runbook id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID runbookId,

        // The runbook's key.
        @Schema(description = "Runbook key", example = "KRBK-02")
        String runbookKey,

        // The runbook's title.
        @Schema(description = "Runbook title", example = "Fail over the production database")
        String runbookTitle
) {
}
