package com.korur.oba.apps.kazan.backup.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Returns one blob container of a storage account source, as the source detail embeds it.
 *
 * Bigger picture:
 * The detail lists the containers the last check found, so a reader sees which ones the vault
 * copies and which one needs attention.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id          the container ID
 * @param name        the container name in Azure
 * @param inVaultCopy whether the vault copies the container
 */
@Schema(description = "Container of a storage account source")
public record BackupSourceContainerSummaryResponse(

        @Schema(description = "Container id", example = "8b9c0d1e-2f3a-4b4c-9d5e-6f7a8b9c0d1e")
        UUID id,

        @Schema(description = "Container name in Azure", example = "invoices")
        String name,

        @Schema(description = "Whether the vault copies the container", example = "true")
        boolean inVaultCopy
) {
}
