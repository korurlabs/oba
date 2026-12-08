package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The protection state of a backup instance.
 *
 * @param status ProtectionConfigured while the copies run as the policy says
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupProtectionStatus(
        @JsonProperty("status") String status
) {
}
