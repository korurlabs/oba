package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalTime;

// 4. Internal

/**
 * Purpose:
 * The schedule and vault retention of an Azure Backup policy.
 *
 * A policy lives in the vault and says when the vault copy is made and how long each copy is kept.
 * Several backup instances can follow the same policy.
 *
 * Example:
 * The policy /subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-backup/providers/Microsoft.DataProtection/backupVaults/contoso-backup-vault/backupPolicies/daily-blob-policy
 * has a backup rule on VaultStore with the repeating interval R/2026-01-01T04:00:00+00:00/P1D and
 * a default retention rule whose VaultStore lifecycle deletes after P90D. This record keeps:
 *
 * - name: daily-blob-policy
 * - scheduleTime: 04:00 (UTC; a start written with another offset is turned into UTC)
 * - schedulePeriod: P1D (once a day)
 * - retentionDays: 90
 *
 * So the storage account is copied to the vault every day at 04:00 UTC and each copy stays in the
 * vault for 90 days. This is the off-site vault copy; it says nothing about the account's own
 * point-in-time restore or soft delete days, which Kazan reads from the storage account.
 *
 * @see "Backup Policies - Get, api-version 2026-07-01: https://learn.microsoft.com/en-us/rest/api/dataprotection/backup-policies/get?view=rest-dataprotection-2026-07-01"
 * @see "Azure Blob backup overview: https://learn.microsoft.com/en-us/azure/backup/blob-backup-overview"
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 *
 * @param name           the policy's name
 * @param scheduleTime   the time of day in UTC the copy to the vault starts, null when the policy
 *                       has no readable schedule
 * @param schedulePeriod how often the copy repeats as an ISO 8601 period, such as P1D; null when
 *                       unreadable
 * @param retentionDays  how many days the default retention rule keeps a copy in the vault, null
 *                       when the policy has none
 */
public record AzureBackupPolicyPayload(
        String name,
        LocalTime scheduleTime,
        String schedulePeriod,
        Integer retentionDays
) {
}
