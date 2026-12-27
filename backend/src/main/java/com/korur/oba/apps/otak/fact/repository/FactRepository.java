package com.korur.oba.apps.otak.fact.repository;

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
import com.korur.oba.apps.otak.fact.entity.Fact;

/**
 * Repository interface for {@link Fact} entity database operations.
 *
 * Organization scoping: every method declared here takes the organization id, so a fact of
 * another organization is not found.
 *
 * The row of a fact is also the lock on its versions: a write that adds a version or changes the
 * status of one first locks the fact, so such writes on one fact run one after another and writes
 * on other facts do not wait.
 *
 * Both locking loads need a running transaction, which holds the lock until it commits or rolls
 * back, and must be the first load of that fact in it. Hibernate does not refresh an entity it
 * already holds, so a fact loaded earlier would keep the counter it had before the wait for the
 * lock.
 */
@Repository
public interface FactRepository extends JpaRepository<Fact, UUID>, JpaSpecificationExecutor<Fact> {

    /**
     * Creates the fact of a key unless the organization already has it, and leaves an existing
     * fact and its counter unchanged. Two first writes of a key at the same moment then both
     * succeed, instead of the second failing on the unique constraint and aborting its
     * transaction.
     *
     * Needs a running transaction. The caller then loads the row with
     * {@link #findByOrganizationIdAndKeyForUpdate}.
     *
     * @param organizationId the organization that owns the fact
     * @param key            the normalized key, in the form a check constraint requires
     * @return 1 when the fact was created, 0 when it already existed
     */
    // Native SQL, because JPQL cannot name a constraint in ON CONFLICT. The id, the counter and the
    // audit moments take their column defaults.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO otak.facts (organization_id, key)
            VALUES (:organizationId, :key)
            ON CONFLICT ON CONSTRAINT facts_organization_id_key_uk DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId,
                       @Param("key") String key);

    /**
     * Loads the fact of a key with a row lock, so that the next version number is taken by one
     * writer at a time.
     *
     * Needs a running transaction and must be the first load of the fact in it; otherwise the
     * counter can be the one from before the wait for the lock.
     *
     * @param organizationId the organization that owns the fact
     * @param key            the normalized key
     * @return the locked fact, or empty when the organization has no fact with the key
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Fact f WHERE f.organizationId = :organizationId AND f.key = :key")
    Optional<Fact> findByOrganizationIdAndKeyForUpdate(@Param("organizationId") UUID organizationId,
                                                       @Param("key") String key);

    /**
     * Loads the fact a version belongs to with a row lock, for a decision on that version.
     *
     * Only the fact is loaded and locked. The version stays unloaded, so the caller reads it after
     * the lock with {@link FactVersionRepository#findByIdAndOrganizationId} and sees the status an
     * earlier decision left. A version loaded before the lock would keep its old status.
     *
     * Needs a running transaction and must be the first load of the fact in it.
     *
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
