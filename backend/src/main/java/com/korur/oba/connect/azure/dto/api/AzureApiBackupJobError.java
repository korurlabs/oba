package com.korur.oba.connect.azure.dto.api;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK

// 4. Internal

/**
 * One error of a failed job. Only the code is read; the message is left out on purpose.
 *
 * @param code Azure's error code, such as UserErrorIncorrectContainersSelectedForOperation
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AzureApiBackupJobError(
        @JsonProperty("code") String code
) {
}
