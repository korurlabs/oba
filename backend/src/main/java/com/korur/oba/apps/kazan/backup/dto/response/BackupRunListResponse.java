package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;

/**
 * Response payload for one backup run in the run list.
 */
@Schema(description = "Backup run list response")
public record BackupRunListResponse(

        @Schema(description = "Backup run id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID id,

        @Schema(description = "Backup source of the run", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID sourceId,

        @Schema(description = "Name of the backup or backup job in Azure",
                example = "3c5d6e7f-8a9b-4c0d-9e1f-2a3b4c5d6e7f")
        String externalName,

        @Schema(description = "SCHEDULED when Azure's schedule started the run, MANUAL when a person did",
                example = "SCHEDULED")
        BackupRunStartedBy startedBy,

        @Schema(description = "IN_PROGRESS, COMPLETED or FAILED", example = "COMPLETED")
        BackupRunStatus status,

        @Schema(description = "When the backup started; its completion for a PostgreSQL backup, as Azure reports "
                + "no start", example = "2026-12-05T04:00:12Z")
        Instant startedAt,

        @Schema(description = "When the backup finished, successful or not; null while in progress",
                nullable = true, example = "2026-12-05T04:03:40Z")
        Instant finishedAt,

        @Schema(description = "How long the backup took, in seconds; null while in progress and for a "
                + "PostgreSQL backup", nullable = true, example = "208")
        Long durationSeconds,

        @Schema(description = "Azure's error code of a failed backup; null otherwise", nullable = true,
                example = "UserErrorMissingRequiredPermissions")
        String errorCode,

        @Schema(description = "When a check first saw the backup, or last updated it while it was in progress",
                example = "2026-12-05T04:15:00Z")
        Instant syncedAt
) {
}
