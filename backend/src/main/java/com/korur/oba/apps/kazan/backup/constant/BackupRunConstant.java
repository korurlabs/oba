package com.korur.oba.apps.kazan.backup.constant;

/**
 * Field names and Azure backup types of the backup runs.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupRunConstant {

    private BackupRunConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Field names ---

    /**
     * Field name constants of the entity, used by the list query and its sort.
     */
    public static final String FIELD_ID = "id";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_SOURCE_ID = "sourceId";
    public static final String FIELD_KIND = "kind";
    public static final String FIELD_COMPLETED_AT = "completedAt";
    public static final String FIELD_EXTERNAL_NAME = "externalName";
    public static final String FIELD_SYNCED_AT = "syncedAt";

    // --- Azure backup types ---

    /**
     * Backup type Azure reports for a backup it took by itself, as part of the automatic backups.
     */
    public static final String AZURE_BACKUP_TYPE_FULL = "Full";

    /**
     * Backup type Azure reports for a backup a person started.
     */
    public static final String AZURE_BACKUP_TYPE_ON_DEMAND = "Customer On-Demand";
}
