package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryQueryServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.service.DeviceInventoryQueryService;

/**
 * Purpose:
 * Reads a Mac's inventory; see {@link DeviceInventoryQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceInventoryQueryServiceImpl implements DeviceInventoryQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceInventoryQueryServiceImpl.class);

    private final DeviceInventoryRepository deviceInventoryRepository;
    private final LoggingService loggingService;

    @Override
    public Optional<DeviceInventory> findInventory(UUID organizationId, UUID deviceId, DeviceInventoryKind kind) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryQueryServiceLogConstant.INVENTORY_FINDING,
                deviceId, kind);
        // Read the one row of that kind of the device, in the organization only.
        Optional<DeviceInventory> inventory =
                deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId, kind);
        // Record whether the Mac has answered that kind.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryQueryServiceLogConstant.INVENTORY_FOUND,
                deviceId, kind, inventory.isPresent());
        return inventory;
    }

    @Override
    public Map<UUID, DeviceInventory> findInventories(UUID organizationId, Collection<UUID> deviceIds,
            DeviceInventoryKind kind) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceInventoryQueryServiceLogConstant.INVENTORIES_FINDING, deviceIds.size(), kind);
        // Read the answer of that kind of each of the Macs, filed under its own device.
        Map<UUID, DeviceInventory> inventoryByDeviceId = findAnswerForEachMac(organizationId, deviceIds, kind);
        // Record how many of the Macs have answered that kind.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceInventoryQueryServiceLogConstant.INVENTORIES_FOUND, deviceIds.size(), kind,
                inventoryByDeviceId.size());
        return inventoryByDeviceId;
    }

    /**
     * Reads the answer of the given kind of each Mac that has one, by device ID. No Macs have no answers, so the
     * database is asked only when some are given.
     */
    private Map<UUID, DeviceInventory> findAnswerForEachMac(UUID organizationId, Collection<UUID> deviceIds,
            DeviceInventoryKind kind) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryQueryServiceLogConstant.STEP_STARTING,
                "findAnswerForEachMac");
        Map<UUID, DeviceInventory> answerForEachMac = new HashMap<>();
        // Without Macs there is nothing to read.
        if (!deviceIds.isEmpty()) {
            // Read the rows of that kind of all the devices at once, in the organization only.
            List<DeviceInventory> inventories = deviceInventoryRepository.findByOrganizationIdAndKindAndDeviceIdIn(
                    organizationId, kind, deviceIds);
            // A Mac holds at most one answer of a kind, so each answer is filed under its own device.
            for (DeviceInventory inventory : inventories) {
                answerForEachMac.put(inventory.getDeviceId(), inventory);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceInventoryQueryServiceLogConstant.STEP_FINISHED,
                "findAnswerForEachMac");
        return answerForEachMac;
    }
}
