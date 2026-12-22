package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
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
 * @updated 2026-12-21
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
}
