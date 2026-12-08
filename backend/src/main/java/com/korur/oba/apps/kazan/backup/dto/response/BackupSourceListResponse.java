package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;

/**
 * Response payload for one backup source in the source list.
 */
@Schema(description = "Backup source list response")
public record BackupSourceListResponse(

        @Schema(description = "Backup source id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        @Schema(description = "Display name, unique in the organization", example = "Production files")
        String name,

        @Schema(description = "AZURE_POSTGRESQL_FLEXIBLE for a PostgreSQL server, AZURE_STORAGE_BLOB for a storage "
                + "account backed up by an Azure Backup vault", example = "AZURE_STORAGE_BLOB")
        BackupSystem system,

        @Schema(description = "Server or storage account name", example = "prodfilessa")
        String resourceName,

        @Schema(description = "PENDING before the first check; HEALTHY, NEEDS_ATTENTION or NO_BACKUPS after a "
                + "successful check; FAILING when the last check failed", example = "HEALTHY")
        BackupSourceStatus status,

        @Schema(description = "Why the source holds its status", example = "RECENT_BACKUP")
        BackupSourceStatusReason statusReason,

        @Schema(description = "Error code of the last failed check, with Entra's AADSTS code after a colon for "
                + "AZR_UPS_009; null after a success", nullable = true, example = "AZR_UPS_009:AADSTS700213")
        String lastError,

        @Schema(description = "Finish of the newest completed backup", nullable = true,
                example = "2026-12-05T04:03:40Z")
        Instant lastBackupAt,

        @Schema(description = "End of the last check, successful or not", nullable = true,
                example = "2026-12-05T09:15:00Z")
        Instant lastSyncedAt,

        @Schema(description = "Days each copy is kept; null until the first successful check", nullable = true,
                example = "30")
        Integer retentionDays,

        @Schema(description = "How often the vault backs up, an ISO 8601 period; null for PostgreSQL",
                nullable = true, example = "P1D")
        String schedulePeriod,

        @Schema(description = "Number of containers the last check found; null for PostgreSQL", nullable = true,
                example = "5")
        Integer containerCount,

        @Schema(description = "Name of the vault that backs the source up; null for PostgreSQL", nullable = true,
                example = "prod-backups")
        String vaultName
) {
}
