package com.korur.oba.apps.kazan.backup.constant.service;

/**
 * Log message constants for the writes of the followed backup vaults.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupVaultServiceLogConstant {

    private BackupVaultServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    // An admin's request to follow a vault, before it is found or saved.
    public static final String VAULT_FOLLOW_RECORDING = "Backup vault follow recording: organizationId={}, "
            + "connectionId={}, vault={}";
    public static final String VAULT_FOLLOW_RECORDED = "Backup vault follow recorded: id={}, organizationId={}, "
            + "followedNow={}";

    // The backup instances a vault lists, before they become sources.
    public static final String INSTANCES_RECORDING = "Backup vault instances recording: vaultId={}, instances={}, "
            + "includeRemoved={}";

    // Instances to follow minus sources added is the number left out because both possible names were taken; the
    // instances without an asset in the inventory get no source and are counted apart.
    public static final String INSTANCES_RECORDED = "Backup vault instances recorded: vaultId={}, toFollow={}, "
            + "sourcesAdded={}, notInInventory={}";

    // A refused discovery about to be stored on the vault.
    public static final String DISCOVERY_FAILURE_RECORDING = "Backup vault discovery failure recording: vaultId={}, "
            + "errorCode={}";
    public static final String DISCOVERY_FAILURE_RECORDED = "Backup vault discovery failure recorded: vaultId={}, "
            + "errorCode={}";
}
