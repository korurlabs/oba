package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;

/**
 * Purpose:
 * Reads and writes the FileVault recovery keys the organization's Macs escrowed. Reads are scoped by
 * the organization, so another organization's key reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Repository
public interface DeviceFileVaultKeyRepository
        extends JpaRepository<DeviceFileVaultKey, UUID>, JpaSpecificationExecutor<DeviceFileVaultKey> {

    /**
     * Purpose:
     * Finds the current escrowed key of a device of the organization.
     *
     * Bigger picture:
     * The current key is the one no newer key replaced; a partial unique index keeps it to one per
     * device.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return the current key; empty when the device has none in the organization
     */
    Optional<DeviceFileVaultKey> findByDeviceIdAndOrganizationIdAndSupersededAtIsNull(UUID deviceId,
            UUID organizationId);

    /**
     * Purpose:
     * Finds the keys of a device of the organization that a newer key replaced.
     *
     * Bigger picture:
     * A Mac may still report a key it had before a rotation; comparing with these keeps such a late
     * report from becoming the current key again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return the superseded keys; empty when the device has none in the organization
     */
    List<DeviceFileVaultKey> findByDeviceIdAndOrganizationIdAndSupersededAtIsNotNull(UUID deviceId,
            UUID organizationId);

    /**
     * Purpose:
     * Tells whether a device of the organization has a current escrowed key.
     *
     * Bigger picture:
     * A Mac whose FileVault is on without such a key was encrypted before Ulak could escrow it, so nobody can
     * unlock its disk through Ulak. The device page flags it; the key itself is not read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param deviceId       the device ID
     * @param organizationId the organization of the request
     * @return true when the device has a current key in the organization
     */
    boolean existsByDeviceIdAndOrganizationIdAndSupersededAtIsNull(UUID deviceId, UUID organizationId);

    /**
     * Purpose:
     * Finds the devices of the organization that have a current escrowed key.
     *
     * Bigger picture:
     * The device list and the device rules judge every Mac at once, so the devices are read in one query and
     * without the keys.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the request
     * @return the device IDs with a current key; empty when no device of the organization has one
     */
    @Query("SELECT k.deviceId FROM DeviceFileVaultKey k "
            + "WHERE k.organizationId = :organizationId AND k.supersededAt IS NULL")
    Set<UUID> findDeviceIdsWithCurrentKey(@Param("organizationId") UUID organizationId);
}
