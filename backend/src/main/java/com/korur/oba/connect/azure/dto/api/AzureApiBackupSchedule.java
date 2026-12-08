package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The schedule of a backup rule.
 *
 * @param repeatingTimeIntervals each written as R/{start with offset}/{period}, such as R/2025-10-07T04:00:00+00:00/P1D
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupSchedule(
        @JsonProperty("repeatingTimeIntervals") List<String> repeatingTimeIntervals
) {
}
