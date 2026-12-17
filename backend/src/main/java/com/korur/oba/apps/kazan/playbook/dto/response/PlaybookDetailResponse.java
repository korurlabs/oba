package com.korur.oba.apps.kazan.playbook.dto.response;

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
 * One playbook with its runbooks, the controls it implements, the assets of its runbooks, its last editor and the version an update sends back.
 *
 * Bigger picture:
 * Returned by the read of one playbook and by every write, so the screen needs no second read after a save. The
 * agent reads it, with the description as guidance, to pick which of the runbooks an incident or a response exercise
 * needs and the order to run them in; the playbook itself keeps no order.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 * @param id                 the playbook ID
 * @param key                the key, such as KPBK-01
 * @param number             the number the key is built from
 * @param title              the title
 * @param description        the scenario in Markdown, or null
 * @param runbooks           the runbooks the agent may choose from, by runbook number
 * @param controls           the controls the playbook implements, by control number
 * @param assets             the distinct assets its runbooks act on, by asset number
 * @param updatedById        the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName  the last name of the last editor, or null
 * @param createdAt          when the playbook was created
 * @param updatedAt          when the playbook was last changed
 * @param version            the version to send with the next update
 */
@Schema(description = "Playbook detail response")
public record PlaybookDetailResponse(

        // The playbook ID.
        @Schema(description = "Playbook id", example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID id,

        // The playbook key, such as KPBK-01.
        @Schema(description = "Key, unique in the organization and never reused", example = "KPBK-01")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "1")
        int number,

        // The playbook title.
        @Schema(description = "Title", example = "Production database outage")
        String title,

        // The scenario in Markdown, or null.
        @Schema(description = "Scenario the playbook answers, Markdown", nullable = true,
                example = "The production database is unreachable or answers with errors.")
        String description,

        // The runbooks by runbook number; a runbook soft deleted behind the delete check is left out.
        @Schema(description = "Runbooks the agent may choose from, by runbook number; the agent decides which apply "
                + "and their order")
        List<PlaybookRunbookResponse> runbooks,

        // The controls the playbook implements, by control number; empty when none.
        @Schema(description = "Controls the playbook implements, by control number; empty when none")
        List<ComplianceRequirementControlResponse> controls,

        // The assets the playbook's runbooks act on, each once, by asset number; a playbook links no asset itself.
        @Schema(description = "Inventory assets its runbooks act on, each once, by asset number; derived from the "
                + "runbooks, empty when none")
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

        // When the playbook was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-09T08:15:00Z")
        Instant createdAt,

        // When the playbook was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-09T09:02:00Z")
        Instant updatedAt,

        // The optimistic locking counter the client sends back with its next update.
        @Schema(description = "Version to send with the next change", example = "3")
        long version
) {
}
