package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The properties of a backup instance that say what is protected, how and in which state.
 *
 * @param dataSourceInfo   the protected resource
 * @param policyInfo       the policy and its parameters for this instance
 * @param protectionStatus whether the copies to the vault run
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupInstanceProperties(
        @JsonProperty("dataSourceInfo") AzureApiBackupDataSourceInfo dataSourceInfo,
        @JsonProperty("policyInfo") AzureApiBackupPolicyInfo policyInfo,
        @JsonProperty("protectionStatus") AzureApiBackupProtectionStatus protectionStatus
) {
}
