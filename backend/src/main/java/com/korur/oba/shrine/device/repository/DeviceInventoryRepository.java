package com.korur.oba.shrine.device.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;

/**
 * Purpose:
 * Reads and writes the inventory answers of an organization's Macs. Every read is scoped by the
 * organization, so another organization's inventory reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Repository
public interface DeviceInventoryRepository
        extends JpaRepository<DeviceInventory, UUID>, JpaSpecificationExecutor<DeviceInventory> {

    /**
     * Purpose:
     * Finds the stored answer of one kind of a device of the organization.
     *
     * Bigger picture:
     * A device has at most one row per kind, which the database holds, so a newer answer updates this
     * row rather than adding another.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param deviceId       the device ID
     * @param organizationId the organization that manages the Mac
     * @param kind           the kind of answer
     * @return the stored answer, empty when the device has none of that kind in the organization
     */
    Optional<DeviceInventory> findByDeviceIdAndOrganizationIdAndKind(UUID deviceId, UUID organizationId,
            DeviceInventoryKind kind);

    /**
     * Purpose:
     * Finds every stored answer of one kind of the organization's devices.
     *
     * Bigger picture:
     * The device rules check all Macs of an organization at once, so their answers are read in one query rather
     * than one per Mac. Served by the index on the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization that manages the Macs
     * @param kind           the kind of answer
     * @return the stored answers, at most one per device
     */
    List<DeviceInventory> findByOrganizationIdAndKind(UUID organizationId, DeviceInventoryKind kind);

    /**
     * Purpose:
     * Finds the stored answers of one kind of the given devices of the organization.
     *
     * Bigger picture:
     * The device list shows a page of Macs, so only the answers of that page are read, in one query. A device
     * of another organization reads as having no answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Macs
     * @param kind           the kind of answer
     * @param deviceIds      the devices whose answers are read; never empty
     * @return the stored answers, at most one per device
     */
    List<DeviceInventory> findByOrganizationIdAndKindAndDeviceIdIn(UUID organizationId, DeviceInventoryKind kind,
            Collection<UUID> deviceIds);
}
