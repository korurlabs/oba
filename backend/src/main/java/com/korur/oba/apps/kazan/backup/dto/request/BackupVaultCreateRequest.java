package com.korur.oba.apps.kazan.backup.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;

/**
 * Request payload to start following the storage accounts an Azure Backup vault backs up.
 */
@Schema(description = "Backup vault create request")
public record BackupVaultCreateRequest(

        @Schema(description = "Azure connection of the organization to read the vault through; it must be "
                + "CONNECTED", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        @NotNull(message = BackupSourceConstant.CONNECTION_ID_REQUIRED_MESSAGE)
        UUID connectionId,

        @Schema(description = "Resource id of the Azure Backup vault", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/"
                        + "Microsoft.DataProtection/backupVaults/prod-backups")
        @NotBlank(message = BackupSourceConstant.RESOURCE_ID_REQUIRED_MESSAGE)
        @Size(max = BackupSourceConstant.RESOURCE_ID_MAX_LENGTH, message = BackupSourceConstant.RESOURCE_ID_SIZE_MESSAGE)
        String resourceId
) {
}
