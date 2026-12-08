package com.korur.oba.apps.kazan.backup.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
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
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One backup of a {@link BackupSource} that a check has seen in Azure: a PostgreSQL backup or a
 * backup job of an Azure Backup vault.
 *
 * Bigger picture:
 * A run is inserted once per Azure name and source. A run still in progress takes Azure's later
 * state at the next check; a finished run is never changed, so a run cited as evidence keeps what
 * it showed, and a backup Azure's retention dropped stays in Oba. Azure reports only the
 * completion of a PostgreSQL backup, so such a run starts and finishes at that moment and has no
 * duration. Runs are soft deleted with their source and only then: the row stays, so deleted
 * evidence that cited the run keeps a valid reference, and every read leaves it out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Entity
@Table(name = "backup_runs", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class BackupRun extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    // The backup's or job's name in Azure, unique per source.
    @Column(name = "external_name", length = 255, nullable = false, updatable = false)
    private String externalName;

    // When Azure started the backup; the completion for a PostgreSQL backup, as Azure reports no start.
    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    // When the backup finished, successful or not; null while it is in progress.
    @Column(name = "finished_at", nullable = true)
    private Instant finishedAt;

    // How long Azure took, in seconds; null while in progress and for a PostgreSQL backup.
    @Column(name = "duration_seconds", nullable = true)
    private Long durationSeconds;

    // Azure's error code of a failed backup, never its message.
    @Column(name = "error_code", length = 255, nullable = true)
    private String errorCode;

    // When a check first saw the backup, or last updated it while it was in progress.
    @Column(name = "synced_at", nullable = false)
    private Instant syncedAt;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "started_by", nullable = false, updatable = false)
    private BackupRunStartedBy startedBy;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private BackupRunStatus status;
}
