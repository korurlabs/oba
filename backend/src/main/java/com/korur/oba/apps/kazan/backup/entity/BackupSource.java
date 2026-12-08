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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * A database whose backups an organization follows in Kazan: a PostgreSQL flexible
 * server in the organization's Azure, read through one of its Azure connections.
 *
 * Bigger picture:
 * The resource id is kept as entered (trimmed) and unique among the organization's
 * live sources case ignored, and its subscription, resource group and server name are
 * kept split out. Retention, geo-redundancy and the earliest restore point are copied
 * from Azure by a sync and stay null until the first one succeeds; the latest backup
 * is the newest completed run Oba has stored. A failed sync keeps them and records
 * only the error code. A source is soft deleted with its {@link BackupRun} rows, so
 * deleted evidence that cited a run keeps a valid reference; every read leaves deleted
 * sources out, and a deleted source frees its name and resource.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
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

    // The Azure resource id as entered, trimmed.
    @Column(name = "resource_id", length = 1024, nullable = false, updatable = false)
    private String resourceId;

    @Column(name = "subscription_id", nullable = false, updatable = false)
    private UUID subscriptionId;

    @Column(name = "resource_group", length = 255, nullable = false, updatable = false)
    private String resourceGroup;

    @Column(name = "server_name", length = 255, nullable = false, updatable = false)
    private String serverName;

    // Display name, unique in the organization; the server name when none was given.
    @Column(name = "name", length = 255, nullable = false)
    private String name;

    // Days Azure keeps backups; null until the first successful sync.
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
}
