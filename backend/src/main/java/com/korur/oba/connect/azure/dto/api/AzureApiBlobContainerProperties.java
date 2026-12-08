package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The properties of a container that tell whether it still exists.
 *
 * @param deleted true for a deleted container kept by the recycle bin
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobContainerProperties(
        @JsonProperty("deleted") Boolean deleted
) {
}
