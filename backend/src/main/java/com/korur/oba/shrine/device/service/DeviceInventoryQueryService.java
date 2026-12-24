package com.korur.oba.shrine.device.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;

/**
 * Purpose:
 * Read side of a Mac's inventory: the latest allowlisted answer of one kind and when it was read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 * @see com.korur.oba.shrine.device.service.impl.DeviceInventoryQueryServiceImpl
 */
public interface DeviceInventoryQueryService {

    /**
     * Purpose:
     * Finds the stored inventory of one kind of a device of the organization.
     *
     * Bigger picture:
     * The read is scoped by the organization, so another organization's inventory reads as missing. A Mac
     * that has not answered that kind yet has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization that manages the Mac
     * @param deviceId       the device ID
     * @param kind           the kind of answer
     * @return the stored inventory, empty when the device has none of that kind in the organization
     */
    Optional<DeviceInventory> findInventory(UUID organizationId, UUID deviceId, DeviceInventoryKind kind);

    /**
     * Purpose:
     * Finds the stored inventory of one kind of each of the given devices of the organization, by device ID.
     *
     * Bigger picture:
     * A list judges every Mac it shows by its last answer, so the answers are read in one query however many
     * Macs it holds. A Mac of another organization, and one that has not answered that kind, has no entry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization that manages the Macs
     * @param deviceIds      the device IDs; empty reads nothing
     * @param kind           the kind of answer
     * @return the stored inventory of each device that has one, by device ID
     */
    Map<UUID, DeviceInventory> findInventories(UUID organizationId, Collection<UUID> deviceIds,
            DeviceInventoryKind kind);
}
