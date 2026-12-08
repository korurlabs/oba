package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * A recovery setting of a blob service that is on or off with a number of days.
 *
 * @param enabled whether the setting is on
 * @param days    the days it reaches back
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBlobRetentionPolicy(
        @JsonProperty("enabled") Boolean enabled,
        @JsonProperty("days") Integer days
) {
}
