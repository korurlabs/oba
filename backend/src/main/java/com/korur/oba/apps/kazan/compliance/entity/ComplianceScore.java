package com.korur.oba.apps.kazan.compliance.entity;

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
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Holds the live compliance score of an organization, computed from its
 * {@link ComplianceControl} rows.
 *
 * Bigger picture:
 * One row per organization, which a unique constraint enforces. The row is
 * created on the first scoring change and doubles as the lock that makes the
 * scoring writes of one organization run one after another. Percentage and
 * level are stored, so the trend reads one row; the percentage per category is
 * computed from the controls when the score is read. Every change that moves the
 * score also writes a {@link ComplianceScoreSnapshot} for the history.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Entity
@Table(name = "compliance_scores", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceScore extends BaseEntity {

    // -------------Atts-----------//

    // Organization the score belongs to, set once on create and never from a request body.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Achieved share of the scorable weight, from 0 to 100; the database checks the range.
    @Builder.Default
    @Column(name = "score_percentage", nullable = false)
    private int scorePercentage = 0;

    // Moment of the last recalculation; null until the first one.
    @Column(name = "last_calculated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastCalculatedAt;

    // -------------Enums-----------//

    // Risk band of the percentage; UNKNOWN while no control is scorable.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "score_level", nullable = false)
    private ComplianceScoreLevel scoreLevel = ComplianceScoreLevel.UNKNOWN;
}
