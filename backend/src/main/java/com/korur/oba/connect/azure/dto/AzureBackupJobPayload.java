package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * One copy of a backup instance to its vault, as Azure's job list reports it. Only Azure's error
 * code is kept, never its message.
 *
 * @param name            the job's name, stable while the job runs
 * @param startTime       when the job started, null when Azure sent no readable time
 * @param endTime         when the job ended, null while it runs
 * @param durationSeconds how long it ran in whole seconds, null when unknown
 * @param status          Azure's status as text, such as InProgress, Completed,
 *                        CompletedWithWarnings, Failed or Cancelled
 * @param userTriggered   true for a job started by hand
 * @param errorCode       Azure's error code of a failed job, null otherwise
 */
public record AzureBackupJobPayload(
        String name,
        Instant startTime,
        Instant endTime,
        Long durationSeconds,
        String status,
        boolean userTriggered,
        String errorCode
) {
}
