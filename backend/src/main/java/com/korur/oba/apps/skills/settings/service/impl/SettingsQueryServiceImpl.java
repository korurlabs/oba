package com.korur.oba.apps.skills.settings.service.impl;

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
import com.korur.oba.apps.skills.settings.constant.service.SettingsServiceLogConstant;
import com.korur.oba.apps.skills.settings.entity.Settings;
import com.korur.oba.apps.skills.settings.repository.SettingsRepository;
import com.korur.oba.apps.skills.settings.service.SettingsQueryService;

/**
 * The {@link SettingsQueryService} implementation.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettingsQueryServiceImpl implements SettingsQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SettingsQueryServiceImpl.class);

    private final SettingsRepository settingsRepository;
    private final LoggingService loggingService;

    @Override
    public Optional<Settings> getEntityByVersionId(UUID organizationId, UUID versionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, SettingsServiceLogConstant.LOADING_VERSION_SETTINGS, versionId);
        return settingsRepository.findByOrganizationIdAndVersionId(organizationId, versionId);
    }
}
