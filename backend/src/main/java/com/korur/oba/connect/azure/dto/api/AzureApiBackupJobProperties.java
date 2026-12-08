package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The properties of a backup job that say what it did and how it ended. Times and duration stay
 * text, so one job Azure writes in an unexpected form never makes the whole page unreadable. The
 * error messages are not read, so they can never be stored.
 *
 * @param backupInstanceId  the resource id of the instance the job ran for
 * @param operationCategory Backup for a copy to the vault
 * @param startTime         when the job started, ISO 8601
 * @param endTime           when the job ended, ISO 8601, absent while it runs
 * @param duration          how long it ran, as a .NET time span such as 00:16:57.4551819
 * @param status            such as InProgress, Completed or Failed
 * @param isUserTriggered   true for a job started by hand
 * @param errorDetails      the errors of a failed job
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupJobProperties(
        @JsonProperty("backupInstanceId") String backupInstanceId,
        @JsonProperty("operationCategory") String operationCategory,
        @JsonProperty("startTime") String startTime,
        @JsonProperty("endTime") String endTime,
        @JsonProperty("duration") String duration,
        @JsonProperty("status") String status,
        @JsonProperty("isUserTriggered") Boolean isUserTriggered,
        @JsonProperty("errorDetails") List<AzureApiBackupJobError> errorDetails
) {
}
