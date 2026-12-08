package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for following a backup vault and discovering its backup instances in Azure.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupVaultDiscoveryServiceLogConstant {

    private BackupVaultDiscoveryServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    // An admin adds a vault, as typed, before any check.
    public static final String VAULT_FOLLOWING = "Backup vault follow requested: organizationId={}, connectionId={}, "
            + "resourceId={}";
    public static final String VAULT_FOLLOWED = "Backup vault followed: id={}, followedNow={}, sourcesAdded={}";

    // A concurrent request followed the same vault first; this one reads that vault back.
    public static final String VAULT_FOLLOWED_CONCURRENTLY = "Backup vault followed by a concurrent request, reading "
            + "it back: organizationId={}, connectionId={}";

    // A new source whose first check failed unexpectedly; it stays PENDING for the hourly check.
    public static final String FIRST_SYNC_FAILED = "First sync of a discovered backup source failed, the source "
            + "stays PENDING: id={}";

    public static final String VAULT_DISCOVERING = "Backup vault discovery started: id={}";
    public static final String VAULT_DISCOVERED = "Backup vault discovery finished: id={}, sourcesAdded={}";

    // Azure refused the list of the vault's backup instances; the refusal is stored on the vault.
    public static final String VAULT_DISCOVERY_REFUSED = "Backup vault discovery refused by Azure: id={}, "
            + "errorCode={}";
}
