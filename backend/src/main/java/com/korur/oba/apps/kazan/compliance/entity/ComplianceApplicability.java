package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Entity recording whether one requirement applies to one organization.
 *
 * No row reads as applicable with no justification. A requirement that does not
 * apply needs a justification, which a check constraint enforces. The row is
 * written by the upsert of
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository#upsert}
 * and never deleted through the API, so updated_by and updated_at show who decided
 * last also after a requirement is set back to applicable.
 */
@Entity
@Table(name = "compliance_applicabilities", schema = "kazan")
@IdClass(ComplianceApplicability.Id.class)
@Builder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceApplicability {

    // -------------Atts-----------//

    @jakarta.persistence.Id
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    @jakarta.persistence.Id
    @Column(name = "requirement_id", nullable = false, updatable = false)
    private UUID requirementId;

    @Column(name = "applicable", nullable = false)
    private boolean applicable;

    // Required when the requirement does not apply; null otherwise or when none was given.
    @Column(name = "justification", length = 2000, nullable = true)
    private String justification;

    // The member who created the row; null once that user is deleted.
    @Column(name = "created_by", nullable = true, updatable = false)
    private UUID createdBy;

    // The member who saved the row last; null once that user is deleted.
    @Column(name = "updated_by", nullable = true)
    private UUID updatedBy;

    @Column(name = "created_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false)
    private Instant updatedAt;

    /**
     * Composite key: organization and requirement.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private UUID organizationId;
        private UUID requirementId;
    }
}
