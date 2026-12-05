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
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Entity representing one backup of a {@link BackupSource} that a sync has seen in Azure.
 *
 * A run is inserted once per Azure backup name and source, and never updated or deleted by a
 * sync, so a backup Azure's retention dropped stays in Oba. Runs go with their source.
 */
@Entity
@Table(name = "backup_runs", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class BackupRun extends BaseEntity {

    // -------------Atts-----------//

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    // The backup's name in Azure, unique per source.
    @Column(name = "external_name", length = 255, nullable = false, updatable = false)
    private String externalName;

    @Column(name = "completed_at", nullable = false, updatable = false)
    private Instant completedAt;

    // When a sync first saw the backup.
    @Column(name = "synced_at", nullable = false, updatable = false)
    private Instant syncedAt;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "kind", nullable = false, updatable = false)
    private BackupRunKind kind;
}
