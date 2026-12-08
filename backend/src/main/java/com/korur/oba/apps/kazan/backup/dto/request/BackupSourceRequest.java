package com.korur.oba.apps.kazan.backup.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;

/**
 * Request payload to start following the backups of an Azure PostgreSQL flexible server, named by its
 * discovered compliance asset. A resource id is still accepted instead of the asset and resolved to the
 * asset with that id, for clients that have not moved to the asset yet.
 */
@Schema(description = "Backup source create request")
public record BackupSourceRequest(

        @Schema(description = "Azure connection of the organization to read the server through; it must be "
                + "CONNECTED", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        @NotNull(message = BackupSourceConstant.CONNECTION_ID_REQUIRED_MESSAGE)
        UUID connectionId,

        @Schema(description = "Compliance asset of the PostgreSQL flexible server: an ACTIVE asset of the "
                + "organization of type AZURE_POSTGRESQL_SERVER; give either this or resourceId", nullable = true,
                example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID assetId,

        @Schema(description = "Deprecated, send assetId instead. Resource id of the PostgreSQL flexible server, "
                + "resolved to the asset with that id; give either this or assetId", nullable = true,
                deprecated = true, example = "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/"
                        + "providers/Microsoft.DBforPostgreSQL/flexibleServers/prod-db")
        @Size(max = BackupSourceConstant.RESOURCE_ID_MAX_LENGTH, message = BackupSourceConstant.RESOURCE_ID_SIZE_MESSAGE)
        String resourceId,

        // Null or blank means the server name.
        @Schema(description = "Display name, unique in the organization; null or blank means the server name",
                nullable = true, example = "Production database")
        @Size(max = BackupSourceConstant.NAME_MAX_LENGTH, message = BackupSourceConstant.NAME_SIZE_MESSAGE)
        String name
) {

    /**
     * The server is named once: by its asset, or by the resource id older clients send, never by both.
     */
    @Schema(hidden = true)
    @AssertTrue(message = BackupSourceConstant.ASSET_OR_RESOURCE_REQUIRED_MESSAGE)
    public boolean isAssetOrResourceGiven() {
        boolean assetGiven = assetId != null;
        boolean resourceGiven = resourceId != null && !resourceId.isBlank();
        return assetGiven != resourceGiven;
    }
}
