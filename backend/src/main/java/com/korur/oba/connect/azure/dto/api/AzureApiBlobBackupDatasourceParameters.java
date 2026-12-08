package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The containers a blob backup covers: listed by name (BlobBackupDatasourceParameters) or all of
 * them with auto-protection (BlobBackupDatasourceParametersForAutoProtection).
 *
 * @param objectType             which of the two kinds this entry is
 * @param containersList         the containers copied to the vault, by name
 * @param autoProtectionSettings the auto-protection, present for that kind only
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobBackupDatasourceParameters(
        @JsonProperty("objectType") String objectType,
        @JsonProperty("containersList") List<String> containersList,
        @JsonProperty("autoProtectionSettings") AzureApiBlobAutoProtectionSettings autoProtectionSettings
) {
}
