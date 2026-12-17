package com.korur.oba.apps.kazan.playbook.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;

/**
 * Purpose:
 * The full new state of a playbook, with the version the client read.
 *
 * Bigger picture:
 * Bound by the playbook update endpoint. A full update: the fields carry the rules of a create, a null description
 * clears it, and the runbook and control IDs become the whole new sets. A stale version is refused with 409.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 * @param title       the title, stored stripped
 * @param description the scenario in Markdown, or null; a blank one is stored as null
 * @param runbookIds  the runbooks the agent may choose from, 1 to 20, each once
 * @param controlIds  the controls the playbook implements, each counted once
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

        // The runbooks the agent may choose from; a List, so a runbook named twice is refused rather than merged.
        @Schema(description = "Runbooks the agent may choose from, 1 to 20, each once; the agent decides which apply "
                + "and their order", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d\"]")
        @NotNull(message = PlaybookConstant.RUNBOOK_IDS_REQUIRED_MESSAGE)
        @Size(min = PlaybookConstant.RUNBOOK_IDS_MIN_SIZE, max = PlaybookConstant.RUNBOOK_IDS_MAX_SIZE,
                message = PlaybookConstant.RUNBOOK_IDS_SIZE_MESSAGE)
        List<@NotNull(message = PlaybookConstant.RUNBOOK_ID_REQUIRED_MESSAGE) UUID> runbookIds,

        // The controls the playbook implements, the whole set; a control named twice counts once.
        @Schema(description = "IDs of the controls the playbook implements, the whole set, at most 50; an empty list "
                + "links none", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[\"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\"]")
        @NotNull(message = PlaybookConstant.CONTROL_IDS_REQUIRED_MESSAGE)
        @Size(max = PlaybookConstant.CONTROL_IDS_MAX_SIZE, message = PlaybookConstant.CONTROL_IDS_SIZE_MESSAGE)
        List<@NotNull(message = PlaybookConstant.CONTROL_ID_REQUIRED_MESSAGE) UUID> controlIds,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The playbook version the change is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        long version
) {
}
