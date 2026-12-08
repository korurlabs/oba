package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One backup instance of a backup vault: what the vault backs up and by which policy.
 *
 * @param id         the full resource id of the instance
 * @param name       the instance's name
 * @param properties the instance's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupInstance(
        @JsonProperty("id") String id,
        @JsonProperty("name") String name,
        @JsonProperty("properties") AzureApiBackupInstanceProperties properties
) {
}
