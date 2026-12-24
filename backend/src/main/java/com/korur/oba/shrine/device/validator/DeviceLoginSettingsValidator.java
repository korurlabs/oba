package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceLoginSettingsConstant;
import com.korur.oba.shrine.device.constant.service.DeviceLoginSettingsServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceLoginSettingsRepository;

/**
 * Purpose:
 * Checks an organization's Mac login settings before they are read, saved or removed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class DeviceLoginSettingsValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceLoginSettingsValidator.class);

    private final DeviceLoginSettingsRepository deviceLoginSettingsRepository;
    private final KeycloakRegistrarClient keycloakRegistrarClient;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has login settings.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @return the settings
     * @throws NotFoundException DEV_NOT_007 when it has none
     */
    public DeviceLoginSettings ensureSettingsExist(UUID organizationId) {
        // Another organization's row is never found, so its settings stay hidden.
        return deviceLoginSettingsRepository.findByOrganizationId(organizationId).orElseThrow(() -> {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DeviceLoginSettingsServiceLogConstant.SETTINGS_NOT_FOUND);
            return new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_LOGIN_SETTINGS_FOUND);
        });
    }

    /**
     * Purpose:
     * Ensures this server may register the organization's Macs at the issuer.
     *
     * Bigger picture:
     * The operator names the organizations and the realm. Refusing here tells the OWNER at once, instead of
     * storing settings that never reach a Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @param issuer         the issuer to save
     * @throws ConflictException DEV_STA_006 when the operator has not set this server up for it
     */
    public void ensureIssuerServed(UUID organizationId, String issuer) {
        // Refuse an organization or realm the operator has not named; the issuer is no secret and is logged.
        if (!keycloakRegistrarClient.canRegister(organizationId, issuer)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DeviceLoginSettingsServiceLogConstant.ISSUER_NOT_SERVED, issuer);
            throw new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_LOGIN_ISSUER_NOT_SERVED);
        }
    }

    /**
     * Purpose:
     * Refuses a change based on another version than the stored one, with 409.
     *
     * Bigger picture:
     * The settings are replaced as a whole, so a change made from an older copy would silently undo a newer
     * change. An organization without a row sends 0; a stored row starts at 1, so a first save from two screens
     * lets only one through. The caller holds the organization's settings lock, so the stored version cannot
     * change before the change is written. The refusal tells the client to reload, and the settings it reloads
     * carry the version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the request
     * @param storedSettings the organization's stored settings, if any
     * @param version        the version the client read
     * @throws ConflictException DEV_STA_007 if the versions differ
     */
    public void ensureVersion(UUID organizationId, Optional<DeviceLoginSettings> storedSettings, long version) {
        // The version stored now: the row's, or the version of no settings while there is no row.
        long storedVersion = findStoredVersion(storedSettings);
        // The client read the stored version, so its change may go through.
        if (version == storedVersion) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, DeviceLoginSettingsServiceLogConstant.VERSION_OUTDATED,
                organizationId, version, storedVersion);
        throw new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_LOGIN_SETTINGS_VERSION_OUTDATED);
    }

    // An organization without a row has no settings, whose version is 0.
    private long findStoredVersion(Optional<DeviceLoginSettings> storedSettings) {
        if (storedSettings.isPresent()) {
            return storedSettings.get().getVersion();
        }
        return DeviceLoginSettingsConstant.NO_SETTINGS_VERSION;
    }
}
