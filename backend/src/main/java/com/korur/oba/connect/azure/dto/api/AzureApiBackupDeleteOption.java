package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * When a copy is deleted.
 *
 * @param duration an ISO 8601 period, such as P90D
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupDeleteOption(
        @JsonProperty("duration") String duration
) {
}
