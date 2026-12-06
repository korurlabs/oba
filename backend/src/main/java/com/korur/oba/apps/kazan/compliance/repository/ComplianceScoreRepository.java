package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;

/**
 * Purpose:
 * Reads and writes the {@link ComplianceScore} row of an organization, its current
 * compliance score.
 *
 * Bigger picture:
 * The row of an organization is also its scoring lock: a scoring write first
 * makes sure the row exists with {@link #insertIfAbsent(UUID)}, then locks it
 * with {@link #findByOrganizationIdForUpdate(UUID)}, so the scoring writes of
 * one organization run one after another and each recalculation sees the
 * controls the previous one wrote. Used by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreServiceImpl},
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreQueryServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceScoreTrendServiceImpl}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceScoreRepository extends JpaRepository<ComplianceScore, UUID>, JpaSpecificationExecutor<ComplianceScore> {

    /**
     * Purpose:
     * Finds the score row of the organization without a lock, for reads.
     *
     * Bigger picture:
     * Serves the Compliance Score page, which only reads and must not wait for a
     * running recalculation.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @return the score row, or empty when the organization was never scored
     */
    Optional<ComplianceScore> findByOrganizationId(UUID organizationId);

    /**
     * Purpose:
     * Loads the score row of the organization with a row lock held until the
     * transaction ends.
     *
     * Bigger picture:
     * The second step of a scoring write, after {@link #insertIfAbsent}: the lock makes
     * two recalculations of one organization run one after the other.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @return the locked row, or empty when it does not exist yet
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ComplianceScore c WHERE c.organizationId = :organizationId")
    Optional<ComplianceScore> findByOrganizationIdForUpdate(@Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Inserts the not-yet-scored row of the organization unless it already has one.
     *
     * Bigger picture:
     * Two first scoring writes of an organization at the same moment then both
     * succeed: one inserts and the other finds the row, instead of the second
     * failing on the unique constraint and aborting its transaction. The table
     * has no id default, so the id is generated here; every other column takes
     * its default.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @return 1 when the row was inserted, 0 when it already existed
     */
    // Native SQL: INSERT ... ON CONFLICT DO NOTHING, so two first scoring writes cannot create two rows
    // or abort on the unique constraint; JPQL has no ON CONFLICT.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO kazan.compliance_scores (id, organization_id)
            VALUES (gen_random_uuid(), :organizationId)
            ON CONFLICT (organization_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId);
}
