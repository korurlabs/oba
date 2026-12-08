package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * Purpose:
 * One copy of a backup instance to its vault, as Azure's job list reports it. Only Azure's error
 * code is kept, never its message.
 *
 * Example:
 * Last night's scheduled copy of the storage account contosodocs to the vault
 * contoso-backup-vault. Azure lists it under
 * /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/contoso-backup-vault/backupJobs
 * with operationCategory Backup, status Completed, startTime 2026-12-07T04:00:12Z, endTime
 * 2026-12-07T04:17:09Z, duration 00:16:57.4551819 and isUserTriggered false. This record keeps:
 *
 * - name: the job's name as Azure gives it, such as 00000000-0000-0000-0000-000000000003
 * - startTime: 2026-12-07T04:00:12Z
 * - endTime: 2026-12-07T04:17:09Z
 * - durationSeconds: 1017 (the fraction of a second is dropped)
 * - status: Completed
 * - userTriggered: false (a scheduled copy, not one started by hand)
 * - errorCode: null
 *
 * Bigger picture:
 * The vault's job list holds the jobs of every instance and every kind (restores too), so only
 * jobs of category Backup for the one instance are turned into this record. Each becomes a backup
 * run of the source; a run still in progress is updated by a later check until it finishes.
 *
 * @see "Jobs - List, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/jobs/list?view=rest-dataprotection-2026-07-01"
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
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
