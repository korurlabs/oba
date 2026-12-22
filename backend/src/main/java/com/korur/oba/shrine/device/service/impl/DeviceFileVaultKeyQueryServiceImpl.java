package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceFileVaultKeyQueryServiceLogConstant;
import com.korur.oba.shrine.device.repository.DeviceFileVaultKeyRepository;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyQueryService;

/**
 * Purpose:
 * Reads which Macs have a FileVault key that counts; see {@link DeviceFileVaultKeyQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceFileVaultKeyQueryServiceImpl implements DeviceFileVaultKeyQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceFileVaultKeyQueryServiceImpl.class);

    private final DeviceFileVaultKeyRepository deviceFileVaultKeyRepository;
    private final LoggingService loggingService;

    @Override
    public Set<UUID> findDevicesWithUsableKey(UUID organizationId, Collection<UUID> deviceIds) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyQueryServiceLogConstant.USABLE_KEYS_FINDING, organizationId, deviceIds.size());
        Set<UUID> devicesWithUsableKey = new HashSet<>();
        // No Macs have no keys, so the database is asked only for some.
        if (!deviceIds.isEmpty()) {
            devicesWithUsableKey.addAll(deviceFileVaultKeyRepository.findDevicesWithUsableKey(organizationId,
                    deviceIds));
        }
        // Record how many of the Macs have a key that counts.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceFileVaultKeyQueryServiceLogConstant.USABLE_KEYS_FOUND, organizationId, deviceIds.size(),
                devicesWithUsableKey.size());
        return devicesWithUsableKey;
    }
}
