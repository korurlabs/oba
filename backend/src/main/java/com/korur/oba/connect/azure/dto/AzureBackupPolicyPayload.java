package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalTime;

// 4. Internal

/**
 * The schedule and vault retention of an Azure Backup policy.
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
