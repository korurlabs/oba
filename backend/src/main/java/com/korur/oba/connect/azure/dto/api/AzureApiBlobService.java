package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * GET .../storageAccounts/{account}/blobServices/default.
 *
 * @param properties the blob service's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobService(
        @JsonProperty("properties") AzureApiBlobServiceProperties properties
) {
}
