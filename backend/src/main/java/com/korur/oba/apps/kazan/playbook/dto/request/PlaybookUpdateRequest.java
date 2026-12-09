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
 * The full new state of a playbook, with the version the client read.
 *
 * Bigger picture:
 * Bound by the playbook update endpoint. A full update: the fields carry the rules of a create, a null description
 * clears it, and the entries replace the stored list as a whole. A stale version is refused with 409.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param title       the title, stored stripped
 * @param description the scenario in Markdown, or null; a blank one is stored as null
 * @param runbooks    the runbook entries in the order the agent weighs them, 1 to 20
 * @param version     the version the client read
 */
@Schema(description = "Playbook update request")
public record PlaybookUpdateRequest(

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
        List<@NotNull(message = PlaybookConstant.RUNBOOK_ENTRY_REQUIRED_MESSAGE) @Valid PlaybookRunbookRequest> runbooks,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The playbook version the change is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
