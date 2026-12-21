package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;

/**
 * Purpose:
 * Reads and writes where each device profile stands on each Mac of the organization. Reads are scoped by
 * the organization, so another organization's row reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Repository
public interface DeviceProfileInstallRepository
        extends JpaRepository<DeviceProfileInstall, UUID>, JpaSpecificationExecutor<DeviceProfileInstall> {

    /**
     * Purpose:
     * Finds the row of a profile on a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param deviceId       the device ID
     * @param profileId      the device profile ID
     * @param organizationId the organization of the request
     * @return the row; empty when no command was ever queued for the profile on the device
     */
    Optional<DeviceProfileInstall> findByDeviceIdAndProfileIdAndOrganizationId(UUID deviceId, UUID profileId,
            UUID organizationId);
}
