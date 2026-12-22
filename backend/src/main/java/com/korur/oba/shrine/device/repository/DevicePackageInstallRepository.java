package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DevicePackageInstall;

/**
 * Purpose:
 * Reads and writes the last install of each device package on each Mac of the organization. Reads are
 * scoped by the organization, so another organization's row reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Repository
public interface DevicePackageInstallRepository
        extends JpaRepository<DevicePackageInstall, UUID>, JpaSpecificationExecutor<DevicePackageInstall> {

    /**
     * Purpose:
     * Finds the row of a package on a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param packageId      the device package ID
     * @param organizationId the organization of the request
     * @return the row; empty when the package was never queued for the device
     */
    Optional<DevicePackageInstall> findByDeviceIdAndPackageIdAndOrganizationId(UUID deviceId, UUID packageId,
            UUID organizationId);
}
