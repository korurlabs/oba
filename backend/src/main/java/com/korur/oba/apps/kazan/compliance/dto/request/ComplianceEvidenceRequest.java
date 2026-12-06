package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;

/**
 * Request payload to create a piece of evidence or replace its fields. Key and
 * number are handed out on create and never sent; the collector is the caller.
 *
 * Exactly one source: the ID that matches the type is set and the others are null;
 * a FILE item sends none and gets its files through the shrine attachments API.
 */
@Schema(description = "Evidence request")
public record ComplianceEvidenceRequest(

        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Security and audit logs collected outside the cluster")
        @NotBlank(message = ComplianceEvidenceConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceEvidenceConstant.TITLE_MAX_LENGTH,
                message = ComplianceEvidenceConstant.TITLE_SIZE_MESSAGE)
        String title,

        @Schema(description = "What the evidence proves, Markdown", nullable = true)
        @Size(max = ComplianceEvidenceConstant.DESCRIPTION_MAX_LENGTH,
                message = ComplianceEvidenceConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        @Schema(description = "Where the evidence comes from", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "PULL_REQUEST")
        @NotNull(message = ComplianceEvidenceConstant.TYPE_REQUIRED_MESSAGE)
        ComplianceEvidenceType type,

        @Schema(description = "Pull request share of the organization; only for PULL_REQUEST", nullable = true)
        UUID pullRequestId,

        @Schema(description = "Ticket of the organization; only for TICKET", nullable = true)
        UUID ticketId,

        @Schema(description = "Backup run of the organization; only for BACKUP_RUN", nullable = true)
        UUID backupRunId,

        @Schema(description = "Date the evidence was collected", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-05")
        @NotNull(message = ComplianceEvidenceConstant.COLLECTED_AT_REQUIRED_MESSAGE)
        LocalDate collectedAt,

        @Schema(description = "Last date the evidence is valid, not before collectedAt", nullable = true,
                example = "2027-03-05")
        LocalDate validUntil
) {
}
