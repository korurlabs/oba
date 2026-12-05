package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;

/**
 * Repository interface for {@link ComplianceApplicability} entity database operations.
 *
 * Every method takes the organization of the request, so another organization's
 * rows are never read or written.
 */
@Repository
public interface ComplianceApplicabilityRepository
        extends JpaRepository<ComplianceApplicability, ComplianceApplicability.Id> {

    /**
     * Finds the organization's applicability rows of these requirements. A requirement
     * without a row is applicable.
     *
     * @param organizationId ID of the organization
     * @param requirementIds IDs of the requirements
     * @return the rows that exist
     */
    List<ComplianceApplicability> findByOrganizationIdAndRequirementIdIn(UUID organizationId,
                                                                        Collection<UUID> requirementIds);

    /**
     * Creates or replaces the organization's applicability of a requirement in one
     * statement, so two first saves at once cannot both insert. The caller becomes
     * updated_by, and created_by on the first save only.
     *
     * @param organizationId ID of the organization
     * @param requirementId  ID of the requirement
     * @param applicable     whether the requirement applies
     * @param justification  the stripped justification, or null
     * @param userId         the member who saves
     * @return the number of rows written, always 1
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO kazan.compliance_applicabilities
                (organization_id, requirement_id, applicable, justification, created_by, updated_by)
            VALUES (:organizationId, :requirementId, :applicable, :justification, :userId, :userId)
            ON CONFLICT (organization_id, requirement_id) DO UPDATE
            SET applicable = EXCLUDED.applicable,
                justification = EXCLUDED.justification,
                updated_by = EXCLUDED.updated_by,
                updated_at = CURRENT_TIMESTAMP
            """, nativeQuery = true)
    int upsert(@Param("organizationId") UUID organizationId, @Param("requirementId") UUID requirementId,
               @Param("applicable") boolean applicable, @Param("justification") String justification,
               @Param("userId") UUID userId);
}
