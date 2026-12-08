package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * GET .../backupVaults/{vault}/backupPolicies/{policy}.
 *
 * @param name       the policy's name
 * @param properties the policy's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupPolicy(
        @JsonProperty("name") String name,
        @JsonProperty("properties") AzureApiBackupPolicyProperties properties
) {
}
