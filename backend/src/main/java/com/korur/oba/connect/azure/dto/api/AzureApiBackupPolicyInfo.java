package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The policy a backup instance follows, with the parameters of this instance.
 *
 * @param policyId         the resource id of the policy in the same vault
 * @param policyParameters the parameters of this instance
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupPolicyInfo(
        @JsonProperty("policyId") String policyId,
        @JsonProperty("policyParameters") AzureApiBackupPolicyParameters policyParameters
) {
}
