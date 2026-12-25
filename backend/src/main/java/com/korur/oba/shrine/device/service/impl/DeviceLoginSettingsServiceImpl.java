package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.constant.service.DeviceLoginSettingsServiceLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.mapper.DeviceLoginSettingsMapper;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;
import com.korur.oba.shrine.device.service.DeviceLoginSettingsService;
import com.korur.oba.shrine.device.validator.DeviceLoginSettingsValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Saves and removes an organization's Mac login settings; see {@link DeviceLoginSettingsService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
public class DeviceLoginSettingsServiceImpl implements DeviceLoginSettingsService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginSettingsServiceImpl.class);

    private final DeviceLoginSettingsRepository deviceLoginSettingsRepository;
    private final DeviceLoginSettingsValidator deviceLoginSettingsValidator;
    private final DeviceLoginSettingsMapper deviceLoginSettingsMapper;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceLoginSettingsResponse saveSettings(User actor, UUID organizationId,
            DeviceLoginSettingsUpdateRequest request) {
        // Record what is saved; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.SETTINGS_SAVING,
                request.issuer(), request.teamId());
        // Settings this server cannot act on are refused, not stored.
        deviceLoginSettingsValidator.ensureIssuerServed(organizationId, request.issuer());
        // One change of the organization's settings at a time.
        deviceLoginSettingsRepository.lockSettings(
                String.format(DeviceLoginSettingsConstant.SETTINGS_LOCK_KEY, organizationId));
        // The settings stored before, if any, are what the audit row shows as replaced.
        Optional<DeviceLoginSettings> storedSettings =
                deviceLoginSettingsRepository.findByOrganizationId(organizationId);
        // A change made from an older copy is refused, so it never overwrites a newer one.
        deviceLoginSettingsValidator.ensureVersion(storedSettings, request.version());
        Map<String, Object> valuesBefore = buildValuesBefore(storedSettings);
        // The stored row takes the new values, or a first save builds a new one.
        DeviceLoginSettings settings = buildSettingsToStore(storedSettings, organizationId, request);
        // Flush now: Hibernate raises the version only at the flush, and the response must carry the new version,
        // because the next change sends it back.
        DeviceLoginSettings savedSettings = deviceLoginSettingsRepository.saveAndFlush(settings);
        // One audit row, committed with the change, because it decides which server signs people in on every Mac.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceLoginSettingsConstant.AUDIT_ACTION_SETTINGS_SAVED,
                DeviceLoginSettingsConstant.AUDIT_ENTITY_TYPE, savedSettings.getId(), valuesBefore,
                deviceLoginSettingsMapper.toAuditValues(savedSettings)));
        // Record the stored values.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.SETTINGS_SAVED,
                savedSettings.getId(), savedSettings.getIssuer(), savedSettings.getTeamId());
        return deviceLoginSettingsMapper.toResponse(savedSettings);
    }

    @Override
    @Transactional
    public void removeSettings(User actor, UUID organizationId) {
        // Record the removal; the caller is on every line of the request already.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.SETTINGS_REMOVING);
        // One change of the organization's settings at a time.
        deviceLoginSettingsRepository.lockSettings(
                String.format(DeviceLoginSettingsConstant.SETTINGS_LOCK_KEY, organizationId));
        // Only stored settings can be removed.
        DeviceLoginSettings settings = deviceLoginSettingsValidator.ensureSettingsExist(organizationId);
        // Without the row no further Mac gets a login profile; a Mac that has one keeps it.
        deviceLoginSettingsRepository.delete(settings);
        // One audit row, committed with the removal.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceLoginSettingsConstant.AUDIT_ACTION_SETTINGS_REMOVED,
                DeviceLoginSettingsConstant.AUDIT_ENTITY_TYPE, settings.getId(),
                deviceLoginSettingsMapper.toAuditValues(settings), null));
        // Record the removed settings.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.SETTINGS_REMOVED,
                settings.getId(), settings.getIssuer());
    }

    /** The audit values of the settings stored before; none for a first save. */
    private Map<String, Object> buildValuesBefore(Optional<DeviceLoginSettings> storedSettings) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.STEP_STARTING,
                "buildValuesBefore");
        Map<String, Object> valuesBefore;
        // A later save shows the values it replaces; a first save replaces nothing and has no old values.
        if (storedSettings.isPresent()) {
            valuesBefore = deviceLoginSettingsMapper.toAuditValues(storedSettings.get());
        } else {
            valuesBefore = null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.STEP_FINISHED,
                "buildValuesBefore");
        return valuesBefore;
    }

    /** The row to store: the stored row with the new values, or a new row for a first save. */
    private DeviceLoginSettings buildSettingsToStore(Optional<DeviceLoginSettings> storedSettings,
            UUID organizationId, DeviceLoginSettingsUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.STEP_STARTING,
                "buildSettingsToStore");
        DeviceLoginSettings settings;
        // A stored row keeps its id and takes the new values, so the audit trail of the organization points at one
        // row; a first save starts it.
        if (storedSettings.isPresent()) {
            settings = storedSettings.get();
            deviceLoginSettingsMapper.updateEntity(settings, request);
        } else {
            settings = deviceLoginSettingsMapper.toEntity(organizationId, request);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceLoginSettingsServiceLogConstant.STEP_FINISHED,
                "buildSettingsToStore");
        return settings;
    }
}
