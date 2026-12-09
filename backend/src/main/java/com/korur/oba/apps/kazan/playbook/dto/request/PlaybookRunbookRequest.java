package com.korur.oba.apps.kazan.playbook.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;

/**
 * Purpose:
 * One entry of a playbook in a create or update request: the runbook it may run and when.
 *
 * Bigger picture:
 * The element of the create and update requests, so its constraints are the stored limits of a
 * {@code PlaybookRunbook} row. The place of the entry in the request list becomes its stored position, the order the
 * agent weighs the entries in. The runbook must be a live runbook of the organization and appear once in the list;
 * the playbook validator checks both.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param runbookId the runbook this entry may run
 * @param condition when the agent runs it, plain text
 */
@Schema(description = "A runbook of a playbook with the condition that says when to run it")
public record PlaybookRunbookRequest(

        // The runbook the entry may run.
        @Schema(description = "Runbook id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        @NotNull(message = PlaybookConstant.RUNBOOK_ID_REQUIRED_MESSAGE)
        UUID runbookId,

        // When the agent runs the runbook; stored stripped.
        @Schema(description = "When to run this runbook, plain text", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "If the production database does not answer health checks")
        @NotBlank(message = PlaybookConstant.CONDITION_REQUIRED_MESSAGE)
        @Size(max = PlaybookConstant.CONDITION_MAX_LENGTH, message = PlaybookConstant.CONDITION_SIZE_MESSAGE)
        String condition
) {
}
