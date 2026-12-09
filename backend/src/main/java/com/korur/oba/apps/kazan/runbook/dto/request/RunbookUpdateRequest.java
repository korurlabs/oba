package com.korur.oba.apps.kazan.runbook.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;

/**
 * Purpose:
 * The full new state of a runbook, with the version the client read.
 *
 * Bigger picture:
 * Bound by the runbook update endpoint. A full update: the fields carry the rules of a create, a null description clears it, and the steps replace the stored list as a whole, step IDs are not read. A stale version is refused with 409.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param title       the title, stored stripped
 * @param description the description in Markdown, or null; a blank one is stored as null
 * @param steps       the steps in the order the agent works them, 1 to 50
 * @param version     the version the client read
 */
@Schema(description = "Runbook update request")
public record RunbookUpdateRequest(

        // Short name of the runbook; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Restore production database to scratch")
        @NotBlank(message = RunbookConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = RunbookConstant.TITLE_MAX_LENGTH, message = RunbookConstant.TITLE_SIZE_MESSAGE)
        String title,

        // Purpose, scope and preconditions in Markdown; a blank one is stored as null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Proves that the production database can be restored within the RTO.")
        @Size(max = RunbookConstant.DESCRIPTION_MAX_LENGTH,
                message = RunbookConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // The steps in order; each is validated as a whole, so a blank step title is refused with 422.
        @Schema(description = "Steps in the order the agent works them, 1 to 50",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = RunbookConstant.STEPS_REQUIRED_MESSAGE)
        @Size(min = RunbookConstant.STEPS_MIN_SIZE, max = RunbookConstant.STEPS_MAX_SIZE,
                message = RunbookConstant.STEPS_SIZE_MESSAGE)
        List<@NotNull(message = RunbookConstant.STEP_REQUIRED_MESSAGE) @Valid RunbookStepRequest> steps,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The runbook version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
