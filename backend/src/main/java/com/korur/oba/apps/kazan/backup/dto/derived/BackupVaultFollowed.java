package com.korur.oba.apps.kazan.backup.dto.derived;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Holds the vault a follow request ended on, and whether the request started following it.
 *
 * Bigger picture:
 * Adding a vault that is already followed keeps the followed one, and the answer says which case
 * happened, so a new vault is reported as created and a repeated add as found.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param vaultId     the followed vault
 * @param followedNow true when this request started following the vault
 */
public record BackupVaultFollowed(

        // The followed vault.
        UUID vaultId,

        // True when this request started following the vault.
        boolean followedNow
) {
}
