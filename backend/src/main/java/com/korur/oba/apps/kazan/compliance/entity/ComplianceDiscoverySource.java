package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Sync state of one discovery source of an organization. Written only through the native
 * statements of {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceDiscoverySourceRepository},
 * so a claim and its release are each one atomic statement.
 */
@Entity
@Table(name = "compliance_discovery_sources", schema = "kazan")
@IdClass(ComplianceDiscoverySource.Id.class)
@Builder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceDiscoverySource {

    // -------------Atts-----------//

    @jakarta.persistence.Id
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
    @Column(name = "last_error", length = 255, nullable = true)
    private String lastError;

    // -------------Enums-----------//

    @jakarta.persistence.Id
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "source", nullable = false, updatable = false)
    private ComplianceAssetSource source;

    /**
     * Composite key: organization and source.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private UUID organizationId;
        private ComplianceAssetSource source;
    }
}
