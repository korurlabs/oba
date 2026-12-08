package com.korur.oba.apps.kazan.backup.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatusReason;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * A resource whose backups an organization follows in Kazan, read through one of its Azure
 * connections: a PostgreSQL flexible server, or a storage account whose blobs an Azure Backup
 * vault backs up.
 *
 * Bigger picture:
 * A source is what is protected: one row per real resource, such as the server contoso-postgres or
 * the storage account contosodocs, with its own status, runs, containers and last successful
 * backup. Many sources share one {@link BackupSystem}; the system field says which kind of resource
 * this is and so which Azure reads the hourly check uses. A PostgreSQL server backs itself up, while
 * a storage account source is protected by a followed {@link BackupVault}, which is never a source
 * itself; that class explains why the vault exists. The Azure resource id is not the source's own:
 * a source points to the compliance asset discovery found for its resource, every Azure read uses
 * that asset's id, and one live source at most follows an asset. A source discovery has not matched
 * yet keeps its own resource id, subscription, resource group and resource name until it is linked.
 * The settings are copied from Azure by a
 * check and stay null until the first one succeeds; the vault settings stay null for PostgreSQL.
 * The latest backup is the newest completed run Oba has stored. A failed check keeps them and
 * records only the error code. A source is soft deleted with its {@link BackupRun} rows, so
 * deleted evidence that cited a run keeps a valid reference; every read leaves deleted sources
 * out, and a deleted source frees its name and resource.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Entity
@Table(name = "backup_sources", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class BackupSource extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the source, set once on create from the request's checked
     * organization and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The Azure connection the source is read through; a live source keeps its connection from being deleted,
    // a connection delete clears it on deleted sources.
    @Column(name = "connection_id", nullable = false, updatable = false)
    private UUID connectionId;

    // The discovered asset whose Azure id the source is read by; its runs prove that asset's backup. Null only
    // for a source discovery has not matched yet, which a later check links once the asset exists.
    @Column(name = "asset_id", nullable = true)
    private UUID assetId;

    // The Azure resource id as entered, trimmed. Kept only for a source discovery has not matched yet, and read
    // only while the asset is null; a source added through its asset has none.
    @Column(name = "resource_id", length = 1024, nullable = true, updatable = false)
    private String resourceId;

    // Read only while the asset is null, like the resource id.
    @Column(name = "subscription_id", nullable = true, updatable = false)
    private UUID subscriptionId;

    // Read only while the asset is null, like the resource id.
    @Column(name = "resource_group", length = 255, nullable = true, updatable = false)
    private String resourceGroup;

    // The server or storage account name, the last segment of the resource id; read only while the asset is null.
    @Column(name = "resource_name", length = 255, nullable = true, updatable = false)
    private String resourceName;

    // Display name, unique in the organization; the resource name when none was given.
    @Column(name = "name", length = 255, nullable = false)
    private String name;

    // Days each copy is kept: the PostgreSQL backup retention, or the default vault retention of the
    // vault policy; null until the first successful check.
    @Column(name = "retention_days", nullable = true)
    private Integer retentionDays;

    // Whether Azure copies backups to the paired region; null until the first successful sync.
    @Column(name = "geo_redundant", nullable = true)
    private Boolean geoRedundant;

    @Column(name = "earliest_restore_at", nullable = true)
    private Instant earliestRestoreAt;

    // Newest completed run stored for the source; null while there is none.
    @Column(name = "last_backup_at", nullable = true)
    private Instant lastBackupAt;

    // When the last sync ended, successful or not.
    @Column(name = "last_synced_at", nullable = true)
    private Instant lastSyncedAt;

    // Error code of the last failed sync, with Entra's AADSTS code for a refused token exchange, never
    // Azure's text; null after a success.
    @Column(name = "last_error", length = 255, nullable = true)
    private String lastError;

    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // The vault that backs the storage account up; null for PostgreSQL, and after the vault row was
    // deleted, which clears it in the database.
    @Column(name = "vault_id", nullable = true, updatable = false)
    private UUID vaultId;

    // The Azure resource id of the vault's backup instance, by which a check reads the source; null for
    // PostgreSQL.
    @Column(name = "backup_instance_id", length = 1024, nullable = true, updatable = false)
    private String backupInstanceId;

    // Whether the vault copies the blobs: the backup instance is protected.
    @Column(name = "vault_copy_enabled", nullable = true)
    private Boolean vaultCopyEnabled;

    // Whether the vault also copies containers created after the backup was set up.
    @Column(name = "auto_protect_containers", nullable = true)
    private Boolean autoProtectContainers;

    // Days the storage account can be rolled back to any moment; null when off.
    @Column(name = "point_in_time_restore_days", nullable = true)
    private Integer pointInTimeRestoreDays;

    // Whether the storage account keeps earlier versions of each blob.
    @Column(name = "versioning_enabled", nullable = true)
    private Boolean versioningEnabled;

    // Days a deleted blob can be recovered; null when off.
    @Column(name = "blob_soft_delete_days", nullable = true)
    private Integer blobSoftDeleteDays;

    // Days a deleted container can be recovered; null when off.
    @Column(name = "container_soft_delete_days", nullable = true)
    private Integer containerSoftDeleteDays;

    // Time of day the vault policy starts a backup, in UTC, the zone Azure stores the policy in.
    @Column(name = "schedule_time", nullable = true)
    private LocalTime scheduleTime;

    // How often the vault policy backs up, as an ISO 8601 period such as P1D.
    @Column(name = "schedule_period", length = 16, nullable = true)
    private String schedulePeriod;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "system", nullable = false, updatable = false)
    private BackupSystem system;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private BackupSourceStatus status = BackupSourceStatus.PENDING;

    // Why the source holds its status.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status_reason", nullable = false)
    private BackupSourceStatusReason statusReason = BackupSourceStatusReason.NOT_CHECKED;
}
