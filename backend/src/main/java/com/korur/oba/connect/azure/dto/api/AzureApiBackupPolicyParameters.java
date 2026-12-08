package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The datasource parameters of a backup instance.
 *
 * @param backupDatasourceParametersList the parameters, one entry per kind
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupPolicyParameters(
        @JsonProperty("backupDatasourceParametersList") List<AzureApiBlobBackupDatasourceParameters> backupDatasourceParametersList
) {
}
