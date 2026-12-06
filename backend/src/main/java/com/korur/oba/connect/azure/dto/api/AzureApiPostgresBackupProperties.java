package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * The properties of one backup of a PostgreSQL flexible server.
 *
 * @param backupType    Full for an automatic backup, Customer On-Demand for one an admin took
 * @param completedTime when the backup completed
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiPostgresBackupProperties(
        @JsonProperty("backupType") String backupType,
        @JsonProperty("completedTime") Instant completedTime
) {
}
