package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One backup as GET .../flexibleServers/{name}/backups lists it. The id, type and source are left
 * out on purpose: the name, type and completion time say what a backup run needs.
 *
 * @param name       Azure's name of the backup
 * @param properties the backup's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiPostgresBackup(
        @JsonProperty("name") String name,
        @JsonProperty("properties") AzureApiPostgresBackupProperties properties
) {
}
