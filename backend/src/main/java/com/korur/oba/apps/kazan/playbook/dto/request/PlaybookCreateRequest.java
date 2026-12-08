package com.korur.oba.apps.kazan.playbook.dto.request;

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
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.apps.kazan.playbook.dto.embedded.PlaybookStep;

/**
 * Purpose:
 * The fields of a new playbook: its title, optional description and steps.
 *
 * Bigger picture:
 * Bound by the playbook create endpoint. The key and number come from the organization's counter, never from the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param title       the title, stored stripped
 * @param description the description in Markdown, or null; a blank one is stored as null
 * @param steps       the steps in the order the agent works them, 1 to 50
 */
@Schema(description = "Playbook create request")
public record PlaybookCreateRequest(

        // Short name of the playbook; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Restore production database to scratch")
        @NotBlank(message = PlaybookConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = PlaybookConstant.TITLE_MAX_LENGTH, message = PlaybookConstant.TITLE_SIZE_MESSAGE)
        String title,

        // Purpose, scope and preconditions in Markdown; a blank one is stored as null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Proves that the production database can be restored within the RTO.")
        @Size(max = PlaybookConstant.DESCRIPTION_MAX_LENGTH,
                message = PlaybookConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // The steps in order; each is validated as a whole, so a blank step title is refused with 422.
        @Schema(description = "Steps in the order the agent works them, 1 to 50",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = PlaybookConstant.STEPS_REQUIRED_MESSAGE)
        @Size(min = PlaybookConstant.STEPS_MIN_SIZE, max = PlaybookConstant.STEPS_MAX_SIZE,
                message = PlaybookConstant.STEPS_SIZE_MESSAGE)
        List<@NotNull(message = PlaybookConstant.STEP_REQUIRED_MESSAGE) @Valid PlaybookStep> steps
) {
}
