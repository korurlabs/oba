package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceLoginSettingsQueryServiceLogConstant;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.mapper.DeviceLoginSettingsMapper;
import com.korur.oba.shrine.device.service.DeviceLoginSettingsQueryService;
import com.korur.oba.shrine.device.validator.DeviceLoginSettingsValidator;

/**
 * Purpose:
 * Reads an organization's Mac login settings; see {@link DeviceLoginSettingsQueryService}.
 *
 * Bigger picture:
 * Every read runs in a read-only transaction, so a read never writes the settings it shows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceLoginSettingsQueryServiceImpl implements DeviceLoginSettingsQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginSettingsQueryServiceImpl.class);

    private final DeviceLoginSettingsValidator deviceLoginSettingsValidator;
    private final DeviceLoginSettingsMapper deviceLoginSettingsMapper;
    private final LoggingService loggingService;

    @Override
    public DeviceLoginSettingsResponse getSettings(UUID organizationId) {
        // Record what was asked; the organization is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceLoginSettingsQueryServiceLogConstant.SETTINGS_READING);
        // An organization without settings has no Korur login on its Macs; another one's row is never found.
        DeviceLoginSettings settings = deviceLoginSettingsValidator.ensureSettingsExist(organizationId);
        // The settings with the version a change must send back.
        DeviceLoginSettingsResponse response = deviceLoginSettingsMapper.toResponse(settings);
        // Record which row was read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsQueryServiceLogConstant.SETTINGS_READ,
                settings.getId(), response.version());
        return response;
    }
}
