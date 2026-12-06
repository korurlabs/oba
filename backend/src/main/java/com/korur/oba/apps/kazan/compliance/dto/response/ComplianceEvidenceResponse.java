package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;

/**
 * Response payload for one piece of evidence, with its one source, the controls it
 * proves and who collected it. The files of a FILE item are read through the shrine
 * attachments API with entity type EVIDENCE and the evidence id. The source, the
 * collector and the last editor are sent as flat fields; the fields of a source
 * other than the type's are null, and a user's fields are null once that user is
 * deleted.
 */
@Schema(description = "Evidence response")
public record ComplianceEvidenceResponse(

        @Schema(description = "Evidence id", example = "6e7f8a9b-0c1d-4e2f-8a3b-4c5d6e7f8a9b")
        UUID id,

        @Schema(description = "Key, unique in the organization and never reused", example = "BW-07")
        String key,

        @Schema(description = "Number within the organization, from 1", example = "7")
        int number,

        @Schema(description = "Title", example = "Security and audit logs collected outside the cluster")
        String title,

        @Schema(description = "What the evidence proves, Markdown", nullable = true)
        String description,

        @Schema(description = "Where the evidence comes from", example = "PULL_REQUEST")
        ComplianceEvidenceType type,

        @Schema(description = "Pull request share; set only for PULL_REQUEST", nullable = true)
        UUID pullRequestId,

        @Schema(description = "Title of the pull request; set only for PULL_REQUEST", nullable = true,
                example = "Collect security and audit logs outside the cluster")
        String pullRequestTitle,

        @Schema(description = "Number of the pull request in its repository; set only for PULL_REQUEST",
                nullable = true, example = "207")
        Integer pullRequestNumber,

        @Schema(description = "Repository of the pull request, owner/name; set only for PULL_REQUEST",
                nullable = true, example = "acme/infrastructure")
        String pullRequestRepository,

        @Schema(description = "Ticket; set only for TICKET", nullable = true)
        UUID ticketId,

        @Schema(description = "Key of the ticket; set only for TICKET", nullable = true, example = "OPS-42")
        String ticketKey,

        @Schema(description = "Title of the ticket; set only for TICKET", nullable = true,
                example = "Quarterly restore test")
        String ticketTitle,

        @Schema(description = "Backup run; set only for BACKUP_RUN", nullable = true)
        UUID backupRunId,

        @Schema(description = "Name of the backup run at its provider; set only for BACKUP_RUN", nullable = true,
                example = "vm-prod-01-2026-12-05")
        String backupRunName,

        @Schema(description = "Completion time of the backup run (UTC); set only for BACKUP_RUN", nullable = true,
                example = "2026-12-05T02:00:00Z")
        Instant backupRunCompletedAt,

        @Schema(description = "Date the evidence was collected", example = "2026-12-05")
        LocalDate collectedAt,

        @Schema(description = "User id of the member who collected it", nullable = true)
        UUID collectedById,

        @Schema(description = "First name of the member who collected it", nullable = true, example = "Ada")
        String collectedByFirstName,

        @Schema(description = "Last name of the member who collected it", nullable = true, example = "Lovelace")
        String collectedByLastName,

        @Schema(description = "Last date the evidence is valid, for periodic evidence", nullable = true,
                example = "2027-03-05")
        LocalDate validUntil,

        @Schema(description = "Controls the evidence proves, by control number")
        List<ComplianceRequirementControlResponse> controls,

        @Schema(description = "User id of the member who last saved it", nullable = true)
        UUID updatedById,

        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        @Schema(description = "Creation time (UTC)", example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
