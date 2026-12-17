package com.korur.oba.apps.kazan.runbook.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;

/**
 * Purpose:
 * One runbook with its steps, the controls it implements, the assets it acts on, its last editor and the version an update sends back.
 *
 * Bigger picture:
 * Returned by the read of one runbook and by every write, so the screen needs no second read after a save.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 * @param id                 the runbook ID
 * @param key                the key, such as KRBK-01
 * @param number             the number the key is built from
 * @param title              the title
 * @param description        the description in Markdown, or null
 * @param steps              the steps in the order the agent works them, each with its ID
 * @param controls           the controls the runbook implements, by control number
 * @param assets             the inventory assets the runbook acts on, by asset number
 * @param updatedById        the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName  the last name of the last editor, or null
 * @param createdAt          when the runbook was created
 * @param updatedAt          when the runbook was last changed
 * @param version            the version to send with the next update
 */
@Schema(description = "Runbook detail response")
public record RunbookDetailResponse(

        // The runbook ID.
        @Schema(description = "Runbook id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID id,

        // The runbook key, such as KRBK-01.
        @Schema(description = "Key, unique in the organization and never reused", example = "KRBK-01")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "1")
        int number,

        // The runbook title.
        @Schema(description = "Title", example = "Restore production database to scratch")
        String title,

        // The description in Markdown, or null.
        @Schema(description = "Description, Markdown", nullable = true,
                example = "Proves that the production database can be restored within the RTO.")
        String description,

        // The steps in order; never empty.
        @Schema(description = "Steps in the order the agent works them")
        List<RunbookStepResponse> steps,

        // The controls the runbook implements, by control number; empty when none.
        @Schema(description = "Controls the runbook implements, by control number; empty when none")
        List<ComplianceRequirementControlResponse> controls,

        // The inventory assets the runbook acts on, by asset number; empty when none.
        @Schema(description = "Inventory assets the runbook acts on, by asset number; empty when none")
        List<ComplianceAssetSummaryResponse> assets,

        // The ID of the last editor, or null.
        @Schema(description = "User id of the member who last saved it", nullable = true,
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID updatedById,

        // The first name of the last editor, or null.
        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        // The last name of the last editor, or null.
        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        // When the runbook was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-08T08:15:00Z")
        Instant createdAt,

        // When the runbook was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-08T09:02:00Z")
        Instant updatedAt,

        // The optimistic locking counter the client sends back with its next update.
        @Schema(description = "Version to send with the next change", example = "3")
        long version
) {
}
