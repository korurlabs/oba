package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;

/**
 * Response payload for one backup source with its connection, its protection settings and its
 * containers.
 */
@Schema(description = "Backup source detail response")
public record BackupSourceDetailResponse(

        @Schema(description = "Backup source id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        @Schema(description = "Display name, unique in the organization", example = "Production files")
        String name,

        @Schema(description = "AZURE_POSTGRESQL_FLEXIBLE for a PostgreSQL server, AZURE_STORAGE_BLOB for a storage "
                + "account backed up by an Azure Backup vault", example = "AZURE_STORAGE_BLOB")
        BackupSystem system,

        @Schema(description = "Server or storage account name, from the asset when the source has one",
                example = "prodfilessa")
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
        String vaultName,

        @Schema(description = "Azure connection the source is read through",
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID connectionId,

        @Schema(description = "Name of the Azure connection; null when it could not be read", nullable = true,
                example = "Production")
        String connectionName,

        @Schema(description = "Azure resource id of the server or storage account: the asset's id, lower case, when "
                + "the source has an asset, else as entered or as the vault reported it",
                example = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/"
                        + "Microsoft.Storage/storageAccounts/prodfilessa")
        String resourceId,

        @Schema(description = "Azure subscription of the resource, from the asset when the source has one", example = "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID subscriptionId,

        @Schema(description = "Name of the subscription; null when the connection no longer lists it",
                nullable = true, example = "Production subscription")
        String subscriptionName,

        @Schema(description = "Azure resource group of the resource, from the asset when the source has one",
                example = "prod")
        String resourceGroup,

        @Schema(description = "Whether PostgreSQL backups are geo-redundant; null until the first successful check "
                + "and for a storage account", nullable = true, example = "false")
        Boolean geoRedundant,

        @Schema(description = "Earliest point the PostgreSQL server can be restored to; null for a storage account",
                nullable = true, example = "2026-11-28T04:12:00Z")
        Instant earliestRestoreAt,

        @Schema(description = "Resource group of the vault; null for PostgreSQL", nullable = true,
                example = "backup")
        String vaultResourceGroup,

        @Schema(description = "Azure resource id of the vault's backup instance; null for PostgreSQL",
                nullable = true, example = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/backup/"
                        + "providers/Microsoft.DataProtection/backupVaults/prod-backups/backupInstances/prodfilessa")
        String backupInstanceId,

        @Schema(description = "Whether the vault copies the blobs; null for PostgreSQL", nullable = true,
                example = "true")
        Boolean vaultCopyEnabled,

        @Schema(description = "Whether the vault also copies containers created later; null for PostgreSQL",
                nullable = true, example = "true")
        Boolean autoProtectContainers,

        @Schema(description = "Days the storage account can be rolled back to any moment; null when off and for "
                + "PostgreSQL", nullable = true, example = "7")
        Integer pointInTimeRestoreDays,

        @Schema(description = "Whether the storage account keeps earlier blob versions; null for PostgreSQL",
                nullable = true, example = "true")
        Boolean versioningEnabled,

        @Schema(description = "Days a deleted blob can be recovered; null when off and for PostgreSQL",
                nullable = true, example = "14")
        Integer blobSoftDeleteDays,

        @Schema(description = "Days a deleted container can be recovered; null when off and for PostgreSQL",
                nullable = true, example = "14")
        Integer containerSoftDeleteDays,

        // A time of day the vault policy stores in UTC, not an instant, so it is sent as HH:mm.
        @Schema(description = "Time of day the vault starts a backup, HH:mm in UTC; null for PostgreSQL",
                type = "string", nullable = true, example = "04:00")
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
        LocalTime scheduleTime,

        @Schema(description = "Containers the last check found, by name; empty for PostgreSQL")
        List<BackupSourceContainerSummaryResponse> containers,

        @Schema(description = "User who created the source; null when that user was deleted or the vault "
                + "discovery added it", nullable = true, example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID createdById,

        @Schema(description = "Creation timestamp", example = "2026-12-01T09:30:00Z")
        Instant createdAt,

        @Schema(description = "Last update timestamp", example = "2026-12-05T09:15:00Z")
        Instant updatedAt,

        @Schema(description = "Compliance asset the source is read through; null while discovery has not matched "
                + "the source", nullable = true, example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID assetId,

        @Schema(description = "The asset the source is read through, with its key and criticality; null while "
                + "discovery has not matched the source", nullable = true)
        ComplianceAssetSummaryResponse asset,

        @Schema(description = "True while discovery has not matched the source to an asset; run asset discovery "
                + "to link it", example = "false")
        boolean assetMissing,

        @Schema(description = "Error code of the vault's last discovery, such as KAZ_STA_039 when it backs up "
                + "storage accounts missing from the asset inventory; null for PostgreSQL and after a clean discovery",
                nullable = true, example = "KAZ_STA_039")
        String vaultLastError
) {
}
