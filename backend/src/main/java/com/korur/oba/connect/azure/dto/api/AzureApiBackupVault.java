package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * GET .../backupVaults/{vault}. Only the name is read: the answer itself proves the vault exists
 * and is visible to the identity.
 *
 * @param name the vault's name as Azure spells it
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupVault(
        @JsonProperty("name") String name
) {
}
