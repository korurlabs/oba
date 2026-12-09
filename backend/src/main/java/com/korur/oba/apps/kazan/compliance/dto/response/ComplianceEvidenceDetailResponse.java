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
 * Purpose:
 * Returns one piece of evidence with everything its edit form needs: the fields of
 * the list row ({@link ComplianceEvidenceListResponse}), the IDs of the controls it
 * proves, and the version.
 *
 * Bigger picture:
 * Returned by GET and PUT /kazan/compliance/evidence/{evidenceId} and POST /kazan/compliance/evidence,
 * built by {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceEvidenceMapper#toDetailResponse}.
 * The control IDs are exactly the full set the update replaces
 * ({@link com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest}),
 * so a client sends them back unchanged unless it edits links. The version is sent
 * back too, so a write against evidence that changed since is refused instead of
 * overwriting the newer change. The source, the collector and the last editor are sent
 * as flat fields; the fields of a source other than the type's are null, and a user's
 * fields are null once that user is deleted.
 *
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the evidence ID
 * @param key the evidence key, such as KEVD-07
 * @param number the number the key is built from
 * @param title the evidence title
 * @param description what the evidence proves, in Markdown, or null
 * @param type where the evidence comes from
 * @param pullRequestId the pull request share, set only for {@link ComplianceEvidenceType#PULL_REQUEST}
 * @param pullRequestTitle the title of the pull request, set only for PULL_REQUEST
 * @param pullRequestNumber the number of the pull request in its repository, set only for PULL_REQUEST
 * @param pullRequestRepository the repository of the pull request as owner/name, set only for PULL_REQUEST
 * @param ticketId the ticket, set only for {@link ComplianceEvidenceType#TICKET} and
 *                 {@link ComplianceEvidenceType#DRILL}
 * @param ticketKey the key of the ticket, set only for TICKET and DRILL
 * @param ticketTitle the title of the ticket, set only for TICKET and DRILL
 * @param backupRunId the backup run, set only for {@link ComplianceEvidenceType#BACKUP_RUN}
 * @param backupRunName the name of the backup run at its provider, set only for BACKUP_RUN
 * @param backupRunCompletedAt when the backup run completed, set only for BACKUP_RUN
 * @param collectedAt the date the evidence was collected
 * @param collectedById the ID of the collector, or null
 * @param collectedByFirstName the first name of the collector, or null
 * @param collectedByLastName the last name of the collector, or null
 * @param validUntil the last date the evidence is valid, or null
 * @param controls the controls the evidence proves
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the evidence was created
 * @param controlIds IDs of every control the evidence proves, sorted; empty when none
 * @param version the version to send with the next write of the evidence
 * @param updatedAt when the evidence was last changed
 */
@Schema(description = "Evidence detail response")
public record ComplianceEvidenceDetailResponse(

        // The evidence ID.
        @Schema(description = "Evidence id", example = "6e7f8a9b-0c1d-4e2f-8a3b-4c5d6e7f8a9b")
        UUID id,

        // The evidence key, such as KEVD-07.
        @Schema(description = "Key, unique in the organization and never reused", example = "KEVD-07")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "7")
        int number,

        // The evidence title.
        @Schema(description = "Title", example = "Security and audit logs collected outside the cluster")
        String title,

        // What the evidence proves, in Markdown, or null.
        @Schema(description = "What the evidence proves, Markdown", nullable = true,
                example = "Pull request that ships the audit logs to a store outside the cluster.")
        String description,

        // Where the evidence comes from.
        @Schema(description = "Where the evidence comes from", example = "PULL_REQUEST")
        ComplianceEvidenceType type,

        // The pull request share, set only for PULL_REQUEST.
        @Schema(description = "Pull request share; set only for PULL_REQUEST", nullable = true,
                example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID pullRequestId,

        // The title of the pull request, set only for PULL_REQUEST.
        @Schema(description = "Title of the pull request; set only for PULL_REQUEST", nullable = true,
                example = "Collect security and audit logs outside the cluster")
        String pullRequestTitle,

        // The number of the pull request in its repository, set only for PULL_REQUEST.
        @Schema(description = "Number of the pull request in its repository; set only for PULL_REQUEST",
                nullable = true, example = "207")
        Integer pullRequestNumber,

        // The repository of the pull request as owner/name, set only for PULL_REQUEST.
        @Schema(description = "Repository of the pull request, owner/name; set only for PULL_REQUEST",
                nullable = true, example = "acme/infrastructure")
        String pullRequestRepository,

        // The ticket, set only for TICKET and DRILL.
        @Schema(description = "Ticket; set only for TICKET and DRILL", nullable = true,
                example = "8c9d0e1f-2a3b-4c4d-9e5f-6a7b8c9d0e1f")
        UUID ticketId,

        // The key of the ticket, set only for TICKET and DRILL.
        @Schema(description = "Key of the ticket; set only for TICKET and DRILL", nullable = true,
                example = "OPS-42")
        String ticketKey,

        // The title of the ticket, set only for TICKET and DRILL.
        @Schema(description = "Title of the ticket; set only for TICKET and DRILL", nullable = true,
                example = "Quarterly restore test")
        String ticketTitle,

        // The backup run, set only for BACKUP_RUN.
        @Schema(description = "Backup run; set only for BACKUP_RUN", nullable = true,
                example = "9d0e1f2a-3b4c-4d5e-8f6a-7b8c9d0e1f2a")
        UUID backupRunId,

        // The name of the backup run at its provider, set only for BACKUP_RUN.
        @Schema(description = "Name of the backup run at its provider; set only for BACKUP_RUN", nullable = true,
                example = "vm-prod-01-2026-12-05")
        String backupRunName,

        // When the backup run completed, set only for BACKUP_RUN.
        @Schema(description = "Completion time of the backup run (UTC); set only for BACKUP_RUN", nullable = true,
                example = "2026-12-05T02:00:00Z")
        Instant backupRunCompletedAt,

        // The date the evidence was collected.
        @Schema(description = "Date the evidence was collected", example = "2026-12-05")
        LocalDate collectedAt,

        // The ID of the collector, or null.
        @Schema(description = "User id of the member who collected it", nullable = true,
                example = "7b8c9d0e-1f2a-4b3c-8d4e-5f6a7b8c9d0e")
        UUID collectedById,

        // The first name of the collector, or null once that user is deleted.
        @Schema(description = "First name of the member who collected it", nullable = true, example = "Ada")
        String collectedByFirstName,

        // The last name of the collector, or null once that user is deleted.
        @Schema(description = "Last name of the member who collected it", nullable = true, example = "Lovelace")
        String collectedByLastName,

        // The last date the evidence is valid, or null when it does not expire.
        @Schema(description = "Last date the evidence is valid, for periodic evidence", nullable = true,
                example = "2027-03-05")
        LocalDate validUntil,

        // The controls the evidence proves.
        @Schema(description = "Controls the evidence proves, by control number",
                example = "[{\"id\": \"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\", \"key\": \"KCTL-51\", \"name\": "
                        + "\"Immutable database backups\", \"outcome\": \"PASS\"}]")
        List<ComplianceRequirementControlResponse> controls,

        // The ID of the last editor, or null.
        @Schema(description = "User id of the member who last saved it", nullable = true,
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID updatedById,

        // The first name of the last editor, or null once that user is deleted.
        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        // The last name of the last editor, or null once that user is deleted.
        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        // When the evidence was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-06T08:15:00Z")
        Instant createdAt,

        // The evidence's full control set, sorted, never null; sent back as the update's controlIds.
        @Schema(description = "IDs of every control the evidence proves, sorted; empty when none",
                example = "[\"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\"]")
        List<UUID> controlIds,

        // The optimistic locking counter the client sends back with its next write.
        @Schema(description = "Version to send with the next change", example = "3")
        long version,

        // When the evidence was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-06T09:02:00Z")
        Instant updatedAt
) {
}
