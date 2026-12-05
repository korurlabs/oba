package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * The properties of a PostgreSQL flexible server, of which only the backup settings are read.
 *
 * @param backup the backup settings, null when Azure sent none
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiPostgresServerProperties(
        @JsonProperty("backup") AzureApiPostgresBackupSettings backup
) {
}
