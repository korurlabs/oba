package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A data store of Azure Backup.
 *
 * @param dataStoreType VaultStore for the vault, OperationalStore for the account itself
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupDataStore(
        @JsonProperty("dataStoreType") String dataStoreType
) {
}
