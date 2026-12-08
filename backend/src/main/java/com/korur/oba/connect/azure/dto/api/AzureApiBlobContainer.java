package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One container of a storage account.
 *
 * @param name       the container's name
 * @param properties the container's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobContainer(
        @JsonProperty("name") String name,
        @JsonProperty("properties") AzureApiBlobContainerProperties properties
) {
}
