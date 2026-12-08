package com.korur.oba.apps.kazan.backup.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.response.BackupVaultDetailResponse;

/**
 * What adding a backup vault gave: the vault with the sources this request added, and whether this request
 * started following it, so the answer is 201 for a new vault and 200 for one already followed.
 */
public record BackupVaultFollowResult(

        // The vault with the sources this request added.
        BackupVaultDetailResponse vault,

        // True when this request started following the vault.
        boolean followedNow
) {
}
