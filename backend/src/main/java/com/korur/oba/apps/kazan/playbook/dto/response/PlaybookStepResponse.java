package com.korur.oba.apps.kazan.playbook.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One stored step of a playbook, as the detail returns it.
 *
 * Bigger picture:
 * Carries the fields of a step request plus the step ID, so a client that sends the steps of a detail back in an
 * update keeps the same shape. The ID is that of the stored row: an update replaces the list as a whole and does not
 * read step IDs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id              the step ID
 * @param title           short name of the step
 * @param instructions    what the agent does, Markdown
 * @param command         the shell command the agent runs, or null for a step without one
 * @param expectedOutcome what the agent compares its result with to pass or fail the step
 */
@Schema(description = "A playbook step the agent performs")
public record PlaybookStepResponse(

        // The step ID.
        @Schema(description = "Step id", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        // Short name of the step.
        @Schema(description = "Title of the step", example = "Find the latest restore point")
        String title,

        // What the agent does, Markdown.
        @Schema(description = "Instructions, Markdown",
                example = "Read the earliest and latest restore time of the production database server.")
        String instructions,

        // The shell command, or null.
        @Schema(description = "Shell command the agent runs; null for a step without one", nullable = true,
                example = "az postgres flexible-server show --name production-db --resource-group production")
        String command,

        // What success looks like.
        @Schema(description = "Outcome that passes the step", example = "The earliest and latest restore time are printed.")
        String expectedOutcome
) {
}
