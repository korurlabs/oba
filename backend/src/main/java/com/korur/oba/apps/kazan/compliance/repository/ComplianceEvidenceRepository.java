package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;

/**
 * Repository interface for {@link ComplianceEvidence} entity database operations.
 *
 * Every method takes the organization of the request, so evidence of another
 * organization reads as absent. The list of the evidence API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceEvidenceSpecification}.
 * Evidence owns its links to controls.
 */
@Repository
public interface ComplianceEvidenceRepository
        extends JpaRepository<ComplianceEvidence, UUID>, JpaSpecificationExecutor<ComplianceEvidence> {

    /**
     * Finds evidence of the organization by ID.
     *
     * @param id             ID of the evidence
     * @param organizationId ID of the organization of the request
     * @return the evidence, or empty when the organization has no such evidence
     */
    Optional<ComplianceEvidence> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Reads the control links of these evidence items with the control's fields, in
     * one query, ordered by control number.
     *
     * @param organizationId ID of the organization of the request
     * @param evidenceIds    IDs of the evidence items
     * @return one entry per link, owned by the evidence
     */
    @Query("""
            SELECT e.id AS ownerId, c.id AS controlId, c.key AS controlKey, c.name AS controlName,
                c.outcome AS outcome
            FROM ComplianceEvidence e
            JOIN e.controls c
            WHERE e.organizationId = :organizationId AND c.organizationId = :organizationId AND e.id IN :evidenceIds
            ORDER BY c.number ASC
            """)
    List<ComplianceControlLinkProjection> findControlLinksByEvidenceIds(@Param("organizationId") UUID organizationId,
                                                              @Param("evidenceIds") Collection<UUID> evidenceIds);

    /**
     * Checks whether evidence of the organization refers to a run of the backup source.
     *
     * @param organizationId ID of the organization of the request
     * @param sourceId       ID of the backup source
     * @return true when at least one evidence item refers to one of its runs
     */
    boolean existsByOrganizationIdAndBackupRun_SourceId(UUID organizationId, UUID sourceId);
}
