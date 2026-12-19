package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceCommandServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.service.DeviceCommandQueryService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Reads the command history of an organization's Macs; see {@link DeviceCommandQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceCommandQueryServiceImpl implements DeviceCommandQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCommandQueryServiceImpl.class);

    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceValidator deviceValidator;
    private final LoggingService loggingService;

    @Override
    public List<DeviceCommand> getCommandHistory(UUID organizationId, UUID deviceId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceCommandServiceLogConstant.COMMAND_HISTORY_READING, deviceId);
        // A device of another organization answers like a missing one, so its id reveals nothing.
        deviceValidator.ensureDeviceExists(organizationId, deviceId);
        // Read every command of the device in the organization, newest first.
        List<DeviceCommand> commandHistory = deviceCommandRepository
                .findByDeviceIdAndOrganizationIdOrderByCreatedAtDescIdDesc(deviceId, organizationId);
        // Record how many commands came back, to explain a history that looks too short.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_HISTORY_READ,
                deviceId, commandHistory.size());
        return commandHistory;
    }
}
