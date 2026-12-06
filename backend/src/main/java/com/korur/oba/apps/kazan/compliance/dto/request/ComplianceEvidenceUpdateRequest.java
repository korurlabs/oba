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
 * Carries the new fields of a piece of evidence and the version they were edited against.
 *
 * Bigger picture:
 * Feeds the evidence register. Key, number and collector stay as the create set
 * them and are never sent. Exactly one source: the ID that matches the type
 * is set and the others are null; a FILE item sends none and gets its files through
 * the shrine attachments API. An edit replaces what the client owns, so an absent
 * description or validity end clears it. The version is the one the client read from
 * the evidence response: when the evidence changed since, the edit is refused with 409
 * and the stored version instead of overwriting the newer change. New evidence is
 * created through {@link ComplianceEvidenceCreateRequest}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param title the evidence title
 * @param description what the evidence proves, in Markdown; optional
 * @param type where the evidence comes from
 * @param pullRequestId the pull request share of the organization; only for {@link ComplianceEvidenceType#PULL_REQUEST}
 * @param ticketId the ticket of the organization; only for TICKET
 * @param backupRunId the backup run of the organization; only for {@link ComplianceEvidenceType#BACKUP_RUN}
 * @param collectedAt the date the evidence was collected
 * @param validUntil the last date the evidence is valid, not before collectedAt; optional
 * @param version the evidence version the edit is based on
 */
@Schema(description = "Evidence update request")
public record ComplianceEvidenceUpdateRequest(

        // What the evidence is, as the register lists it; stored stripped.
        @Schema(description = "Title", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "Security and audit logs collected outside the cluster")
        @NotBlank(message = ComplianceEvidenceConstant.TITLE_REQUIRED_MESSAGE)
        @Size(max = ComplianceEvidenceConstant.TITLE_MAX_LENGTH,
                message = ComplianceEvidenceConstant.TITLE_SIZE_MESSAGE)
        String title,

        // What the evidence proves, in Markdown; optional, a blank one is stored as null.
        @Schema(description = "What the evidence proves, Markdown", nullable = true)
        @Size(max = ComplianceEvidenceConstant.DESCRIPTION_MAX_LENGTH,
                message = ComplianceEvidenceConstant.DESCRIPTION_SIZE_MESSAGE)
        String description,

        // Names the one source the evidence has, so the matching ID below must be set.
        @Schema(description = "Where the evidence comes from", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "PULL_REQUEST")
        @NotNull(message = ComplianceEvidenceConstant.TYPE_REQUIRED_MESSAGE)
        ComplianceEvidenceType type,

        // The pull request share of the organization; set only for PULL_REQUEST.
        @Schema(description = "Pull request share of the organization; only for PULL_REQUEST", nullable = true)
        UUID pullRequestId,

        // The ticket of the organization; set only for TICKET.
        @Schema(description = "Ticket of the organization; only for TICKET", nullable = true)
        UUID ticketId,

        // The backup run of the organization; set only for BACKUP_RUN.
        @Schema(description = "Backup run of the organization; only for BACKUP_RUN", nullable = true)
        UUID backupRunId,

        // The day the proof was gathered.
        @Schema(description = "Date the evidence was collected", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-05")
        @NotNull(message = ComplianceEvidenceConstant.COLLECTED_AT_REQUIRED_MESSAGE)
        LocalDate collectedAt,

        // The last day the proof counts, for periodic evidence; optional, never before collectedAt.
        @Schema(description = "Last date the evidence is valid, not before collectedAt", nullable = true,
                example = "2027-03-05")
        LocalDate validUntil,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The evidence version the change is based on", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "3")
        long version
) {
}
