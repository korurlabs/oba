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
 * Purpose:
 * Carries the replacement fields of a piece of evidence, the body of
 * PUT /kazan/compliance/evidence/{evidenceId}, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceEvidenceController#updateEvidence}.
 *
 * Bigger picture:
 * An edit replaces every field the client owns, with the source rules of
 * {@link ComplianceEvidenceCreateRequest}: exactly the ID that matches the type is set
 * and the others are null. Key, number and collector never change, so audit records
 * that cite the item stay valid.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param title the evidence title
 * @param description what the evidence proves, in Markdown; optional
 * @param type where the evidence comes from
 * @param pullRequestId the pull request share of the organization; only for {@link ComplianceEvidenceType#PULL_REQUEST}
 * @param ticketId the ticket of the organization; only for {@link ComplianceEvidenceType#TICKET}
 * @param backupRunId the backup run of the organization; only for {@link ComplianceEvidenceType#BACKUP_RUN}
 * @param collectedAt the date the evidence was collected
 * @param validUntil the last date the evidence is valid, not before collectedAt; optional
 */
@Schema(description = "Evidence update request")
public record ComplianceEvidenceUpdateRequest(
        // Short name of the item, cited in audits; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Security and audit logs collected outside the cluster")
        @NotBlank(message = ComplianceEvidenceConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceEvidenceConstant.TITLE_MAX_LENGTH,
                message = ComplianceEvidenceConstant.TITLE_SIZE_MESSAGE)
        String title,

        // What the item proves, in Markdown; a blank one is stored as null.
        @Schema(description = "What the evidence proves, Markdown", nullable = true)
        @Size(max = ComplianceEvidenceConstant.DESCRIPTION_MAX_LENGTH,
                message = ComplianceEvidenceConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // Kind of source, which decides the one source ID that may be set.
        @Schema(description = "Where the evidence comes from", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "PULL_REQUEST")
        @NotNull(message = ComplianceEvidenceConstant.TYPE_REQUIRED_MESSAGE)
        ComplianceEvidenceType type,

        // Source of a PULL_REQUEST item; null for every other type.
        @Schema(description = "Pull request share of the organization; only for PULL_REQUEST", nullable = true)
        UUID pullRequestId,

        // Source of a TICKET item; null for every other type.
        @Schema(description = "Ticket of the organization; only for TICKET", nullable = true)
        UUID ticketId,

        // Source of a BACKUP_RUN item; null for every other type.
        @Schema(description = "Backup run of the organization; only for BACKUP_RUN", nullable = true)
        UUID backupRunId,

        // Day the item was collected, which starts its validity.
        @Schema(description = "Date the evidence was collected", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-05")
        @NotNull(message = ComplianceEvidenceConstant.COLLECTED_AT_REQUIRED_MESSAGE)
        LocalDate collectedAt,

        // Last day the item counts; null for evidence that does not expire.
        @Schema(description = "Last date the evidence is valid, not before collectedAt", nullable = true,
                example = "2027-03-05")
        LocalDate validUntil
) {
}
