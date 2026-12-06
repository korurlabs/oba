package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * A PostgreSQL flexible server and its backups, read through one connection in one call of
 * {@link com.korur.oba.connect.azure.service.AzureResourceManagerQueryService}.
 *
 * @param server  the server's backup settings
 * @param backups the server's backups in Azure's order, empty when it has none
 */
public record AzurePostgresServerBackupsPayload(
        AzurePostgresServerPayload server,
        List<AzurePostgresBackupPayload> backups
) {
}
