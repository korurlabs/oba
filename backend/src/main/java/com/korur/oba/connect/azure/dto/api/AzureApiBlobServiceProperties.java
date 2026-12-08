package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The recovery settings of a storage account's blob service.
 *
 * @param isVersioningEnabled            whether earlier versions of a blob are kept
 * @param deleteRetentionPolicy          the recycle bin of deleted blobs
 * @param containerDeleteRetentionPolicy the recycle bin of deleted containers
 * @param restorePolicy                  point-in-time restore of the blobs
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobServiceProperties(
        @JsonProperty("isVersioningEnabled") Boolean isVersioningEnabled,
        @JsonProperty("deleteRetentionPolicy") AzureApiBlobRetentionPolicy deleteRetentionPolicy,
        @JsonProperty("containerDeleteRetentionPolicy") AzureApiBlobRetentionPolicy containerDeleteRetentionPolicy,
        @JsonProperty("restorePolicy") AzureApiBlobRetentionPolicy restorePolicy
) {
}
