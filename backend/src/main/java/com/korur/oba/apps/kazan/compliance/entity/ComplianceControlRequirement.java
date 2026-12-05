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
 * Entity linking one control of an organization to a requirement it serves.
 *
 * The database references the control together with its organization, so a link
 * to another organization's control cannot exist, and deleting a control deletes
 * its links. Links are inserted by
 * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRequirementRepository#insertIfAbsent}
 * and only ever inserted or deleted, never changed.
 */
@Entity
@Table(name = "compliance_control_requirements", schema = "kazan")
@IdClass(ComplianceControlRequirement.Id.class)
@Builder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceControlRequirement {

    // -------------Atts-----------//

    @jakarta.persistence.Id
    @Column(name = "control_id", nullable = false, updatable = false)
    private UUID controlId;

    @jakarta.persistence.Id
    @Column(name = "requirement_id", nullable = false, updatable = false)
    private UUID requirementId;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // The member who added the link; null once that user is deleted.
    @Column(name = "created_by", nullable = true, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Composite key: control and requirement.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        private UUID controlId;
        private UUID requirementId;
    }
}
