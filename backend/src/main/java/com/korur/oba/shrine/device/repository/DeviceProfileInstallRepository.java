package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.List;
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
 * @updated 2026-12-22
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

    /**
     * Purpose:
     * Finds the row whose last command is the given one.
     *
     * Bigger picture:
     * A Mac's answer decides the row only while its command is still the row's last one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param lastCommandId  the command ID
     * @param organizationId the organization of the command
     * @return the row; empty when a newer command replaced it or the command is no profile command
     */
    Optional<DeviceProfileInstall> findByLastCommandIdAndOrganizationId(UUID lastCommandId, UUID organizationId);

    /**
     * Purpose:
     * Finds every profile row of a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return the rows; empty when no profile command was ever queued for the device
     */
    List<DeviceProfileInstall> findByDeviceIdAndOrganizationId(UUID deviceId, UUID organizationId);
}
