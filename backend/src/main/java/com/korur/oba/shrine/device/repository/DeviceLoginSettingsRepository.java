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
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;

/**
 * Purpose:
 * Reads and writes where the people of an organization sign in on their Macs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Repository
public interface DeviceLoginSettingsRepository extends JpaRepository<DeviceLoginSettings, UUID>,
        JpaSpecificationExecutor<DeviceLoginSettings> {

    /**
     * Purpose:
     * Finds the login settings of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @return the settings; empty when its Macs have no Korur login
     */
    Optional<DeviceLoginSettings> findByOrganizationId(UUID organizationId);

    /**
     * Purpose:
     * Serialises the changes of an organization's settings until the caller's transaction ends, so parallel
     * first saves cannot both insert the row and each audit row shows the values it really replaced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param lockKey the key of the lock, derived from the organization's ID
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS login_lock",
            nativeQuery = true)
    long lockSettings(@Param("lockKey") String lockKey);
}
