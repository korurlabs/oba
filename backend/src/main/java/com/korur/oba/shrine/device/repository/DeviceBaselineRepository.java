package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceBaseline;

/**
 * Purpose:
 * Reads and writes the device baselines in shrine.device_baselines.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Repository
public interface DeviceBaselineRepository extends JpaRepository<DeviceBaseline, UUID>,
        JpaSpecificationExecutor<DeviceBaseline> {

    /**
     * Purpose:
     * Finds the baseline the organization set.
     *
     * Bigger picture:
     * The unique key on the organization keeps it to one row.
     *
     * @param organizationId the organization
     * @return the baseline, empty when the organization runs on the defaults
     */
    Optional<DeviceBaseline> findByOrganizationId(UUID organizationId);

    /**
     * Purpose:
     * Serialises the changes of one organization's baseline until the caller's transaction ends.
     *
     * Bigger picture:
     * Parallel changes would otherwise both insert the first row, or both compare against the same old
     * baseline and both audit and email it. Works before any row exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param lockKey the key of the lock, derived from the organization's ID
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS baseline_lock",
            nativeQuery = true)
    long lockBaseline(@Param("lockKey") String lockKey);
}
