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

/**
 * Purpose:
 * The fields of a new playbook: its title, optional scenario description and runbook entries.
 *
 * Bigger picture:
 * Bound by the playbook create endpoint. The key and number come from the organization's counter, never from the
 * request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param title       the title, stored stripped
 * @param description the scenario in Markdown, or null; a blank one is stored as null
 * @param runbooks    the runbook entries in the order the agent weighs them, 1 to 20
 */
@Schema(description = "Playbook create request")
public record PlaybookCreateRequest(

        // Short name of the playbook; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Production database outage")
        @NotBlank(message = PlaybookConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = PlaybookConstant.TITLE_MAX_LENGTH, message = PlaybookConstant.TITLE_SIZE_MESSAGE)
        String title,

        // The scenario in Markdown; a blank one is stored as null.
        @Schema(description = "Scenario the playbook answers, Markdown", nullable = true,
                example = "The production database is unreachable or answers with errors.")
        @Size(max = PlaybookConstant.DESCRIPTION_MAX_LENGTH,
                message = PlaybookConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // The entries in order; each is validated as a whole, so a blank condition is refused with 422.
        @Schema(description = "Runbooks in the order the agent weighs them, 1 to 20, each runbook once",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = PlaybookConstant.RUNBOOKS_REQUIRED_MESSAGE)
        @Size(min = PlaybookConstant.RUNBOOKS_MIN_SIZE, max = PlaybookConstant.RUNBOOKS_MAX_SIZE,
                message = PlaybookConstant.RUNBOOKS_SIZE_MESSAGE)
        List<@NotNull(message = PlaybookConstant.RUNBOOK_ENTRY_REQUIRED_MESSAGE) @Valid PlaybookRunbookRequest> runbooks
) {
}
