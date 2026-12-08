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
 * Purpose:
 * Reads and writes the organization's {@link ComplianceApplicability} rows, its
 * decision whether a requirement of a framework applies to it.
 *
 * Bigger picture:
 * Every method takes the organization of the request, so another organization's
 * rows are never read or written. Reads are JPQL; only the save is native, since
 * JPQL has no INSERT ... ON CONFLICT. Used by the applicability write
 * ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceApplicabilityServiceImpl}) and by the requirement
 * and readiness reads ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl}).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceApplicabilityRepository extends JpaRepository<ComplianceApplicability, UUID> {

    /**
     * Purpose:
     * Finds the organization's applicability rows of these requirements.
     *
     * Bigger picture:
     * A requirement without a row is applicable, so callers treat a missing row as
     * applicable instead of seeding one row per requirement (see
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl#isApplicable}).
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param requirementIds IDs of the requirements
     * @return the rows that exist
     */
    @Query("""
            SELECT a FROM ComplianceApplicability a
            WHERE a.organizationId = :organizationId AND a.requirementId IN :requirementIds
            """)
    List<ComplianceApplicability> findRows(@Param("organizationId") UUID organizationId,
                                           @Param("requirementIds") Collection<UUID> requirementIds);

    /**
     * Background:
     * The organization's first decision on a requirement creates its applicability
     * row; every later decision changes that one row, so it shows who decided last.
     *
     * The Problem:
     * Two saves of the same requirement at the same moment both find no row. With a
     * plain insert the second fails on the unique key of organization and requirement
     * and aborts its transaction. Inserting with DO NOTHING and then locking and
     * updating the row takes three statements and leaves a branch for a row deleted
     * between them.
     *
     * Troubleshoot:
     * JPQL has no INSERT ... ON CONFLICT, and a select before the insert leaves the
     * same race open.
     *
     * Solution:
     * One native upsert. The first save inserts the row; a later or concurrent one
     * hits the unique key and updates applicable, the justification, the last editor
     * and updated_at of the existing row instead. PostgreSQL locks the conflicting row
     * for the update, so two saves of the same requirement run one after the other and
     * the last one wins. The id and created_at take their column defaults, and
     * created_by_id stays the member of the first save. The persistence context is
     * flushed before the statement, so it runs against the transaction's current state.
     *
     * @docType PROBLEM
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param requirementId ID of the requirement
     * @param applicable whether the requirement applies
     * @param justification the stripped justification, or null
     * @param userId the member who saves
     * @return 1, the row inserted or updated
     */
    // Native SQL: one INSERT ... ON CONFLICT DO UPDATE creates or changes the row in a single statement,
    // so two first saves of the same requirement cannot create two rows or fail; JPQL has no upsert.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO kazan.compliance_applicabilities
                (organization_id, requirement_id, applicable, justification, created_by_id, updated_by_id)
            VALUES (:organizationId, :requirementId, :applicable, :justification, :userId, :userId)
            ON CONFLICT (organization_id, requirement_id)
            DO UPDATE SET applicable = EXCLUDED.applicable,
                          justification = EXCLUDED.justification,
                          updated_by_id = EXCLUDED.updated_by_id,
                          updated_at = now()
            """, nativeQuery = true)
    int upsert(@Param("organizationId") UUID organizationId, @Param("requirementId") UUID requirementId,
               @Param("applicable") boolean applicable, @Param("justification") String justification,
               @Param("userId") UUID userId);
}
