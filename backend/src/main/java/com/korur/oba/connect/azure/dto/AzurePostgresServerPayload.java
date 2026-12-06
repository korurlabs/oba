package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * The backup settings of a PostgreSQL flexible server, as the identity of a connection reads them.
 *
 * @param backupRetentionDays how many days Azure keeps the server's automatic backups
 * @param geoRedundantBackup  true when Azure also keeps the backups in the paired region
 * @param earliestRestoreAt   the earliest point in time the server can be restored to, null when
 *                            Azure names none yet, as for a server that is still being created
 */
public record AzurePostgresServerPayload(
        int backupRetentionDays,
        boolean geoRedundantBackup,
        Instant earliestRestoreAt
) {
}
