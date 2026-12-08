package com.korur.oba.connect.azure.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * The recovery settings of a storage account's blob service. A day count is null when its setting
 * is off.
 *
 * @param versioningEnabled       whether earlier versions of a blob are kept
 * @param pointInTimeRestoreDays  the days point-in-time restore reaches back, null when off
 * @param blobSoftDeleteDays      the days a deleted blob stays recoverable, null when off
 * @param containerSoftDeleteDays the days a deleted container stays recoverable, null when off
 */
public record AzureBlobServicePayload(
        boolean versioningEnabled,
        Integer pointInTimeRestoreDays,
        Integer blobSoftDeleteDays,
        Integer containerSoftDeleteDays
) {
}
