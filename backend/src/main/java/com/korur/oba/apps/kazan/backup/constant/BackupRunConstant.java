package com.korur.oba.apps.kazan.backup.constant;

/**
 * Field names, mapping defaults and the Azure backup types and job statuses of the backup runs.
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
    public static final String FIELD_EXTERNAL_NAME = "externalName";
    public static final String FIELD_SYNCED_AT = "syncedAt";
    public static final String FIELD_STARTED_BY = "startedBy";
    public static final String FIELD_STARTED_AT = "startedAt";
    public static final String FIELD_FINISHED_AT = "finishedAt";
    public static final String FIELD_STATUS = "status";

    // --- Mapping defaults ---

    /**
     * Status of a PostgreSQL run: Azure lists a PostgreSQL backup only once it completed. A String,
     * because a mapping constant takes only a compile-time String.
     */
    public static final String POSTGRES_RUN_STATUS = "COMPLETED";

    // --- Azure backup job statuses ---

    /**
     * Job statuses Azure reports for a vault backup job that finished. Every other status, such as
     * InProgress, Cancelling or Paused, means the job can still change.
     */
    public static final String AZURE_JOB_STATUS_COMPLETED = "Completed";
    public static final String AZURE_JOB_STATUS_COMPLETED_WITH_WARNINGS = "CompletedWithWarnings";
    public static final String AZURE_JOB_STATUS_FAILED = "Failed";
    public static final String AZURE_JOB_STATUS_CANCELLED = "Cancelled";
    // --- Azure backup types ---

    /**
     * Backup type Azure reports for a backup a person started.
     */
    public static final String AZURE_BACKUP_TYPE_ON_DEMAND = "Customer On-Demand";
}
