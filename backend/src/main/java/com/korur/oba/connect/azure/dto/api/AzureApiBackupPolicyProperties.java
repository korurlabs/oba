package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The rules of a backup policy.
 *
 * @param policyRules the backup and retention rules
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupPolicyProperties(
        @JsonProperty("policyRules") List<AzureApiBackupPolicyRule> policyRules
) {
}
