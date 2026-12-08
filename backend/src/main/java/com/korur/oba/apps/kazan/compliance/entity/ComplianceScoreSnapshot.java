package com.korur.oba.apps.kazan.compliance.entity;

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
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Records a past value of an organization's {@link ComplianceScore}, the source of
 * the trend chart.
 *
 * Bigger picture:
 * Append only: a row is inserted when a control change moves the percentage or
 * the level, and is never updated or deleted by the application. It keeps no link
 * to a control, so the history survives deleting one. Every column is therefore
 * fixed after insert.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Entity
@Table(name = "compliance_score_snapshots", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceScoreSnapshot extends BaseEntity {

    // -------------Atts-----------//

    // Organization whose score history the row belongs to.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The score percentage right after the change, from 0 to 100.
    @Column(name = "score_percentage", nullable = false, updatable = false)
    private int scorePercentage;

    // User whose change caused the snapshot; null for a system change or once the user is deleted.
    @Column(name = "performed_by_id", nullable = true, updatable = false)
    private UUID performedById;

    // Moment the score changed, from the injected clock.
    @Column(name = "taken_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant takenAt;

    // -------------Enums-----------//

    // The risk band right after the change.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "score_level", nullable = false, updatable = false)
    private ComplianceScoreLevel scoreLevel;

    // Kind of control change that moved the score.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "event_type", nullable = false, updatable = false)
    private ComplianceScoreSnapshotEventType eventType;
}
