package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * How long the copies in one data store are kept.
 *
 * @param deleteAfter     when a copy is deleted
 * @param sourceDataStore the data store the copies are in
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupLifecycle(
        @JsonProperty("deleteAfter") AzureApiBackupDeleteOption deleteAfter,
        @JsonProperty("sourceDataStore") AzureApiBackupDataStore sourceDataStore
) {
}
