package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The resource a backup instance protects.
 *
 * @param datasourceType what is backed up, such as Microsoft.Storage/storageAccounts/blobServices
 * @param resourceId     the resource id of the protected resource, such as the storage account
 * @param resourceName   the name of the protected resource
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupDataSourceInfo(
        @JsonProperty("datasourceType") String datasourceType,
        @JsonProperty("resourceID") String resourceId,
        @JsonProperty("resourceName") String resourceName
) {
}
