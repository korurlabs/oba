package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * When a backup rule runs.
 *
 * @param schedule the schedule of the rule
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupTrigger(
        @JsonProperty("schedule") AzureApiBackupSchedule schedule
) {
}
