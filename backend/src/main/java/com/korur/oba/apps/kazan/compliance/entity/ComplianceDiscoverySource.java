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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Represents the sync state of one discovery source of an organization: whether a sync holds it, when it last ran,
 * when it last read everything and the error of its last failed run.
 *
 * Bigger picture:
 * A find counts as missing when it was last seen before the last success of its source, so this row decides which
 * finds look gone. It is written only through the native statements of
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository}, so a claim and its
 * release are each one atomic statement; the organization and source pair is unique and is the claim's conflict
 * target.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Entity
@Table(name = "compliance_discovery_sources", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceDiscoverySource extends BaseEntity {

    // -------------Atts-----------//

    // Organization the state belongs to; with the source it names one row.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Set while a sync runs; a claim older than 15 minutes is taken over.
    @Column(name = "running_since", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant runningSince;

    // The last finished run, successful or not.
    @Column(name = "last_run_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastRunAt;

    // The start of the last run that read everything of the source.
    @Column(name = "last_succeeded_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastSucceededAt;

    // Error code of the last failed run; null after a success.
    @Column(name = "last_error", length = ComplianceDiscoveryConstant.LAST_ERROR_MAX_LENGTH, nullable = true)
    private String lastError;

    // -------------Enums-----------//

    // The source this state tracks; never MANUAL, which the database checks.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "source", nullable = false, updatable = false)
    private ComplianceAssetSource source;
}
