package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;

/**
 * Response payload for one backup source of an organization.
 */
@Schema(description = "Backup source response")
public record BackupSourceResponse(

        @Schema(description = "Backup source id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        @Schema(description = "Azure connection the source is read through",
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID connectionId,

        @Schema(description = "Name of the Azure connection; null when it could not be read", nullable = true,
                example = "Production")
        String connectionName,

        @Schema(description = "System of the source", example = "AZURE_POSTGRESQL_FLEXIBLE")
        BackupSystem system,

        @Schema(description = "Azure resource id as entered",
                example = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/"
                        + "Microsoft.DBforPostgreSQL/flexibleServers/prod-db")
        String resourceId,

        @Schema(description = "Azure subscription of the resource", example = "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID subscriptionId,

        @Schema(description = "Azure resource group of the resource", example = "prod")
        String resourceGroup,

        @Schema(description = "Server name", example = "prod-db")
        String serverName,

        @Schema(description = "Display name, unique in the organization", example = "Production database")
        String name,

        @Schema(description = "PENDING before the first sync; HEALTHY when the latest backup is at most 26 hours "
                + "old; STALE when older or none; FAILING when the last sync failed", example = "HEALTHY")
        BackupSourceStatus status,

        @Schema(description = "Days Azure keeps backups; null until the first successful sync", nullable = true,
                example = "7")
        Integer retentionDays,

        @Schema(description = "Whether backups are geo-redundant; null until the first successful sync",
                nullable = true, example = "false")
        Boolean geoRedundant,

        @Schema(description = "Earliest point the server can be restored to", nullable = true,
                example = "2026-11-28T04:12:00Z")
        Instant earliestRestoreAt,

        @Schema(description = "Completion of the newest stored backup", nullable = true,
                example = "2026-12-05T03:10:00Z")
        Instant lastBackupAt,

        @Schema(description = "End of the last sync, successful or not", nullable = true,
                example = "2026-12-05T09:15:00Z")
        Instant lastSyncedAt,

        @Schema(description = "Error code of the last failed sync, with Entra's AADSTS code after a colon for "
                + "AZR_UPS_009; null after a success", nullable = true, example = "AZR_UPS_009:AADSTS700213")
        String lastError,

        @Schema(description = "User who created the source; null when that user was deleted", nullable = true,
                example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID createdById,

        @Schema(description = "Creation timestamp", example = "2026-12-01T09:30:00Z")
        Instant createdAt,

        @Schema(description = "Last update timestamp", example = "2026-12-05T09:15:00Z")
        Instant updatedAt
) {
}
