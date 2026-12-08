package com.korur.oba.apps.kazan.compliance.dto.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookConstant;
import com.korur.oba.dojo.annotation.NullOrNotBlank;

/**
 * Purpose:
 * One step of a playbook: what the agent does, the optional shell command it runs and the outcome that counts as
 * success.
 *
 * Bigger picture:
 * Stored as an element of the JSONB list {@code kazan.compliance_playbooks.steps}, whose order is the order the agent
 * works the steps in, and sent and returned as is by the playbook endpoints. The same record is the element of the
 * create and update requests, so its constraints are the stored limits. Every step is performed by the agent; a
 * drill run copies the steps at Start, so a later edit never changes a run.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param title           short name of the step
 * @param instructions    what the agent does, Markdown
 * @param command         the shell command the agent runs, or null for a step without one
 * @param expectedOutcome what the agent compares its result with to pass or fail the step
 */
@Schema(description = "A playbook step the agent performs")
public record CompliancePlaybookStep(

        // Short name of the step; stored stripped.
        @Schema(description = "Title of the step", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Find the latest restore point")
        @NotBlank(message = CompliancePlaybookConstant.STEP_TITLE_REQUIRED_MESSAGE)
        @Size(max = CompliancePlaybookConstant.STEP_TITLE_MAX_LENGTH,
                message = CompliancePlaybookConstant.STEP_TITLE_SIZE_MESSAGE)
        String title,

        // What the agent does, Markdown; stored stripped.
        @Schema(description = "Instructions, Markdown", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Read the earliest and latest restore time of the production database server.")
        @NotBlank(message = CompliancePlaybookConstant.STEP_INSTRUCTIONS_REQUIRED_MESSAGE)
        @Size(max = CompliancePlaybookConstant.STEP_INSTRUCTIONS_MAX_LENGTH,
                message = CompliancePlaybookConstant.STEP_INSTRUCTIONS_SIZE_MESSAGE)
        String instructions,

        // The shell command, or null; a blank one is refused so a step never carries an empty command.
        @Schema(description = "Shell command the agent runs; null for a step without one", nullable = true,
                example = "az postgres flexible-server show --name production-db --resource-group production")
        @NullOrNotBlank(message = CompliancePlaybookConstant.STEP_COMMAND_BLANK_MESSAGE)
        @Size(max = CompliancePlaybookConstant.STEP_COMMAND_MAX_LENGTH,
                message = CompliancePlaybookConstant.STEP_COMMAND_SIZE_MESSAGE)
        String command,

        // What success looks like; stored stripped.
        @Schema(description = "Outcome that passes the step", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "The earliest and latest restore time are printed.")
        @NotBlank(message = CompliancePlaybookConstant.STEP_EXPECTED_OUTCOME_REQUIRED_MESSAGE)
        @Size(max = CompliancePlaybookConstant.STEP_EXPECTED_OUTCOME_MAX_LENGTH,
                message = CompliancePlaybookConstant.STEP_EXPECTED_OUTCOME_SIZE_MESSAGE)
        String expectedOutcome
) {
}
