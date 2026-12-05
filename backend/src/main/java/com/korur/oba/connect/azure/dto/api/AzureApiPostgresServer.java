package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A PostgreSQL flexible server as GET .../flexibleServers/{name} returns it. Everything but the
 * backup settings is left out on purpose: a backup read needs nothing else.
 *
 * @param properties the server's properties
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiPostgresServer(
        @JsonProperty("properties") AzureApiPostgresServerProperties properties
) {
}
