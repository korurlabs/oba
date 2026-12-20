package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceSecretReveal;

/**
 * Purpose:
 * Records the reveals of the organization's Mac secrets and counts them for the reveal budget.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface DeviceSecretRevealRepository
        extends JpaRepository<DeviceSecretReveal, UUID>, JpaSpecificationExecutor<DeviceSecretReveal> {

    /**
     * Serialises the reveals of one organization until the caller's transaction ends, so parallel
     * reveals cannot all count the same budget and all pass. Works before any row exists.
     *
     * @param lockKey the key of the lock, derived from the organization's ID
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS reveal_lock",
            nativeQuery = true)
    long lockReveals(@Param("lockKey") String lockKey);

    /**
     * Counts the organization's reveals since a time, of every kind.
     *
     * @param organizationId the organization of the request
     * @param since          the start of the budget window, inclusive
     * @return the number of reveals
     */
    long countByOrganizationIdAndRevealedAtGreaterThanEqual(UUID organizationId, Instant since);
}
