package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One job of a backup vault, such as one copy of a backup instance to the vault.
 *
 * @param name       the job's name, a GUID that stays the same while the job runs
 * @param properties the job's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupJob(
        @JsonProperty("name") String name,
        @JsonProperty("properties") AzureApiBackupJobProperties properties
) {
}
