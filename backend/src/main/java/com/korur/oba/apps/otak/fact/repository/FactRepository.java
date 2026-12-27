package com.korur.oba.apps.otak.fact.repository;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
import com.korur.oba.apps.otak.fact.entity.Fact;

/**
 * Purpose:
 * Stores each {@link Fact}, finds it with or without a lock, and pages through the facts of an organization. Every
 * method declared here is scoped to the organization id it takes.
 *
 * Bigger picture:
 * The row of a fact is also the lock on its versions: a write that adds one or changes its status locks the fact first,
 * so writes on one fact run in turn and other facts do not wait. The transaction holds the lock until it ends.
 * Hibernate does not refresh an entity it already holds, so after an earlier load the counter would be stale.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Repository
public interface FactRepository extends JpaRepository<Fact, UUID>, JpaSpecificationExecutor<Fact> {

    /**
     * Creates the fact of a key, or leaves the existing one and its counter unchanged, so two simultaneous first writes
     * of a key both succeed instead of the second failing on the unique constraint and aborting its transaction. Needs
     * a running transaction, in which the caller then loads the row with {@link #findByOrganizationIdAndKeyForUpdate}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization that owns the fact
     * @param key            the normalized key, in the form a check constraint requires
     * @return 1 when the fact was created, 0 when it already existed
     */
    // Native SQL, as JPQL cannot name a constraint in ON CONFLICT; id, counter and audit moments take column defaults.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO otak.facts (organization_id, key)
            VALUES (:organizationId, :key)
            ON CONFLICT ON CONSTRAINT facts_organization_id_key_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId,
                       @Param("key") String key);

    /**
     * Finds the fact of a key without a lock, so a read-only transaction can use it and no write has to wait. A write
     * uses {@link #findByOrganizationIdAndKeyForUpdate} instead.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization that owns the fact
     * @param key            the normalized key
     * @return the fact, or empty when the organization has no fact with the key
     */
    Optional<Fact> findByOrganizationIdAndKey(UUID organizationId, String key);

    /**
     * Finds one page of the facts of an organization, without a lock. A fact is included whatever the status of its
     * versions, which {@link FactVersionRepository#findByOrganizationIdAndFactIdIn} then reads for the whole page.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization that owns the facts
     * @param pageable       the page, its size and the order of the facts
     * @return the facts of the page, with the total number of facts of the organization
     */
    Page<Fact> findByOrganizationId(UUID organizationId, Pageable pageable);

    /**
     * Locks the fact of a key, so version numbers are taken in turn. Must be its first load in a running transaction.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization that owns the fact
     * @param key            the normalized key
     * @return the locked fact, or empty when the organization has no fact with the key
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Fact f WHERE f.organizationId = :organizationId AND f.key = :key")
    Optional<Fact> findByOrganizationIdAndKeyForUpdate(@Param("organizationId") UUID organizationId,
                                                       @Param("key") String key);

    /**
     * Locks the fact of a version, to decide on it. Must be its first load in a running transaction. The version stays
     * unloaded and unlocked, so {@link FactVersionRepository#findByIdAndOrganizationId} then reads its current status.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param versionId      the identifier of the version
     * @param organizationId the organization that owns the fact
     * @return the locked fact, or empty when the organization has no version with the id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT f FROM Fact f
            WHERE f.organizationId = :organizationId
              AND f.id = (SELECT v.fact.id FROM FactVersion v WHERE v.id = :versionId)
            """)
    Optional<Fact> findByVersionIdAndOrganizationIdForUpdate(@Param("versionId") UUID versionId,
                                                             @Param("organizationId") UUID organizationId);
}
