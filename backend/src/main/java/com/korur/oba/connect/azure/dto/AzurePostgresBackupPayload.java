package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * One completed backup of a PostgreSQL flexible server.
 *
 * @param name        Azure's name of the backup
 * @param backupType  Azure's type as text, such as Full or Customer On-Demand, because Azure owns
 *                    the list of types
 * @param completedAt when the backup completed
 */
public record AzurePostgresBackupPayload(
        String name,
        String backupType,
        Instant completedAt
) {
}
