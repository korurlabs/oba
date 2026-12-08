package com.korur.oba.apps.kazan.backup.constant;

/**
 * Field names, limits, validation messages and sync rules of the backup sources.
 * The limits repeat the column lengths of kazan.backup_sources.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class BackupSourceConstant {

    private BackupSourceConstant() {
        // Private constructor to prevent instantiation
    }

    // --- Field names ---

    /**
     * Field name constants of the entity, used by the list query, its sort and the error values.
     */
    public static final String FIELD_ID = "id";
    public static final String FIELD_SOURCE_ID = "sourceId";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_CONNECTION_ID = "connectionId";
    public static final String FIELD_SUBSCRIPTION_ID = "subscriptionId";
    public static final String FIELD_RESOURCE_ID = "resourceId";
    public static final String FIELD_ASSET_ID = "assetId";
    public static final String FIELD_SYSTEM = "system";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_RESOURCE_NAME = "resourceName";
    public static final String FIELD_RETENTION_DAYS = "retentionDays";
    public static final String FIELD_LAST_BACKUP_AT = "lastBackupAt";
    public static final String FIELD_LAST_SYNCED_AT = "lastSyncedAt";
    public static final String FIELD_CREATED_AT = "createdAt";

    // --- Limits ---

    /**
     * Longest resource id; the column uses the same limit.
     */
    public static final int RESOURCE_ID_MAX_LENGTH = 1024;

    /**
     * Longest display name; the column uses the same limit.
     */
    public static final int NAME_MAX_LENGTH = 255;

    /**
     * Longest search text; nothing longer than a name can match one.
     */
    public static final int SEARCH_MAX_LENGTH = 255;

    // --- Mapping defaults ---

    /**
     * System of a source an admin adds by hand: a PostgreSQL server. A String, because a mapping constant takes
     * only a compile-time String.
     */
    public static final String DEFAULT_SYSTEM = "AZURE_POSTGRESQL_FLEXIBLE";

    /**
     * Status of a new source, before its first sync. A String for the same reason.
     */
    public static final String DEFAULT_STATUS = "PENDING";

    /**
     * Status reason of a new source, before its first check. A String for the same reason.
     */
    public static final String DEFAULT_STATUS_REASON = "NOT_CHECKED";

    /**
     * System of a source added by vault discovery: a storage account whose blobs the vault backs
     * up. A String for the same reason.
     */
    public static final String STORAGE_BLOB_SYSTEM = "AZURE_STORAGE_BLOB";

    // --- Sync ---

    /**
     * How old the latest backup may be for the source to be HEALTHY, in hours: a daily backup
     * plus two hours of slack.
     */
    public static final long HEALTHY_BACKUP_MAX_AGE_HOURS = 26;

    /**
     * Property of the cron of the hourly sync, with its default after the colon.
     */
    public static final String SYNC_CRON_PROPERTY = "${scheduling.backup-source-sync.cron:0 15 * * * *}";

    // --- Constraints ---

    /**
     * Unique constraint on organization and name, which backs the name check against a
     * concurrent write.
     */
    public static final String NAME_UNIQUE_CONSTRAINT = "backup_sources_organization_id_name_uk";

    /**
     * Unique index on the asset of the live sources, which backs the asset check against a
     * concurrent write: one live source per asset.
     */
    public static final String ASSET_UNIQUE_CONSTRAINT = "backup_sources_asset_id_uk";

    // --- Search ---

    public static final String LIKE_WILDCARD = "%";
    public static final char LIKE_ESCAPE = '\\';
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    // --- Validation messages ---

    public static final String CONNECTION_ID_REQUIRED_MESSAGE = "Connection id is required";
    public static final String RESOURCE_ID_REQUIRED_MESSAGE = "Resource id is required";
    public static final String ASSET_OR_RESOURCE_REQUIRED_MESSAGE = "Give either an asset id or a resource id";
    public static final String RESOURCE_ID_SIZE_MESSAGE = "Resource id must not exceed 1024 characters";
    public static final String NAME_SIZE_MESSAGE = "Name must not exceed 255 characters";
    public static final String SEARCH_SIZE_MESSAGE = "Search must not exceed 255 characters";
}
