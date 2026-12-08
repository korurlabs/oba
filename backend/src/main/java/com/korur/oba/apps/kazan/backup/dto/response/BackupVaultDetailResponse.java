package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Response payload for a followed Azure Backup vault, with the sources the request added.
 */
@Schema(description = "Backup vault detail response")
public record BackupVaultDetailResponse(

        @Schema(description = "Backup vault id", example = "9c0d1e2f-3a4b-4c5d-8e6f-7a8b9c0d1e2f")
        UUID id,

        @Schema(description = "Vault name", example = "prod-backups")
        String name,

        @Schema(description = "Azure resource id of the vault as entered",
                example = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/"
                        + "Microsoft.DataProtection/backupVaults/prod-backups")
        String resourceId,

        @Schema(description = "Sources this request added, one per storage account not followed yet; empty "
                + "when the vault backs up nothing new")
        List<BackupSourceSummaryResponse> sources,

        @Schema(description = "Azure resource ids of the storage accounts the vault backs up that got no source, "
                + "because no ACTIVE storage account asset of the organization has that id; empty when every one "
                + "is in the asset inventory", example = "[\"/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/"
                + "resourceGroups/prod/providers/Microsoft.Storage/storageAccounts/prodarchivesa\"]")
        List<String> resourcesNotInInventory
) {
}
