package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;

/**
 * Repository interface for {@link ComplianceApplicability} entity database operations.
 *
 * Every method takes the organization of the request, so another organization's
 * rows are never read or written. Reads are JPQL; only the first insert is native,
 * since JPQL has no INSERT ... ON CONFLICT.
 */
@Repository
public interface ComplianceApplicabilityRepository extends JpaRepository<ComplianceApplicability, UUID> {

    /**
     * Finds the organization's applicability rows of these requirements. A requirement
     * without a row is applicable.
     *
     * @param organizationId ID of the organization
     * @param requirementIds IDs of the requirements
     * @return the rows that exist
     */
    @Query("""
            SELECT a FROM ComplianceApplicability a
            WHERE a.organizationId = :organizationId AND a.requirement.id IN :requirementIds
            """)
    List<ComplianceApplicability> findRows(@Param("organizationId") UUID organizationId,
                                           @Param("requirementIds") Collection<UUID> requirementIds);

    /**
     * Loads the organization's applicability row of a requirement with a row lock
     * held until the transaction ends.
     *
     * @param organizationId ID of the organization
     * @param requirementId  ID of the requirement
     * @return the locked row, or empty when the organization has no row for it
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT a FROM ComplianceApplicability a
            WHERE a.organizationId = :organizationId AND a.requirement.id = :requirementId
            """)
    Optional<ComplianceApplicability> findForUpdate(@Param("organizationId") UUID organizationId,
                                                    @Param("requirementId") UUID requirementId);

    /**
     * Inserts the organization's first applicability row of a requirement unless
     * it already has one. Native, since JPQL has no INSERT ... ON CONFLICT: two
     * first saves at the same moment then both succeed, one inserting and the
     * other updating the row through {@link #findForUpdate(UUID, UUID)}, instead
     * of the second failing on the unique key and aborting its transaction. The
     * id and the timestamps take their column defaults.
     *
     * @param organizationId ID of the organization
     * @param requirementId  ID of the requirement
     * @param applicable     whether the requirement applies
     * @param justification  the stripped justification, or null
     * @param userId         the member who saves
     * @return 1 when the row was inserted, 0 when it already existed
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO kazan.compliance_applicabilities
                (organization_id, requirement_id, applicable, justification, created_by_id, updated_by_id)
            VALUES (:organizationId, :requirementId, :applicable, :justification, :userId, :userId)
            ON CONFLICT (organization_id, requirement_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId, @Param("requirementId") UUID requirementId,
                       @Param("applicable") boolean applicable, @Param("justification") String justification,
                       @Param("userId") UUID userId);
}
