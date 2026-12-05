package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;

/**
 * Response payload for one backup run of a backup source.
 */
@Schema(description = "Backup run response")
public record BackupRunResponse(

        @Schema(description = "Backup run id", example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
        UUID id,

        @Schema(description = "Backup source of the run", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID sourceId,

        @Schema(description = "Name of the backup in Azure", example = "backup_638680000000000000")
        String externalName,

        @Schema(description = "Kind of the backup", example = "FULL")
        BackupRunKind kind,

        @Schema(description = "When the backup completed", example = "2026-12-05T03:10:00Z")
        Instant completedAt,

        @Schema(description = "When a sync first saw the backup", example = "2026-12-05T04:15:00Z")
        Instant syncedAt
) {
}
