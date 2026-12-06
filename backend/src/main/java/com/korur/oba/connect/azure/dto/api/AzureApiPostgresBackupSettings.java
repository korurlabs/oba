package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * The properties.backup object of a PostgreSQL flexible server. The fields are boxed, because Azure
 * may leave any of them out.
 *
 * @param backupRetentionDays how many days Azure keeps the automatic backups, null when absent
 * @param geoRedundantBackup  Enabled or Disabled
 * @param earliestRestoreDate the earliest restore point, null when Azure names none
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiPostgresBackupSettings(
        @JsonProperty("backupRetentionDays") Integer backupRetentionDays,
        @JsonProperty("geoRedundantBackup") String geoRedundantBackup,
        @JsonProperty("earliestRestoreDate") Instant earliestRestoreDate
) {
}
