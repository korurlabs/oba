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
import com.korur.oba.shrine.device.entity.DevicePackage;

/**
 * Purpose:
 * Reads and writes the installer packages of the organization's Macs. Reads are scoped by the
 * organization, so another organization's package reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Repository
public interface DevicePackageRepository
        extends JpaRepository<DevicePackage, UUID>, JpaSpecificationExecutor<DevicePackage> {

    /**
     * Purpose:
     * Finds a package of the organization by its id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param id             the device package ID
     * @param organizationId the organization of the request
     * @return the package; empty when the organization has none with the id
     */
    Optional<DevicePackage> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a package of the organization by the bundle identifier of the app it installs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @param identifier     the bundle identifier
     * @return the package; empty when the organization has none for the app
     */
    Optional<DevicePackage> findByOrganizationIdAndIdentifier(UUID organizationId, String identifier);

    /**
     * Purpose:
     * Serialises the registrations of one app of the organization until the caller's transaction ends, so
     * parallel registrations cannot both insert the first row or both replace the same old file. Works before
     * any row exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param lockKey the key of the lock, derived from the organization's ID and the app's bundle identifier
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS package_lock",
            nativeQuery = true)
    long lockPackage(@Param("lockKey") String lockKey);
}
