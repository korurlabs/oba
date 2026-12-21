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
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceDeclarationServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.service.DeviceDeclarationService;

/**
 * Purpose:
 * Implements {@link DeviceDeclarationService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class DeviceDeclarationServiceImpl implements DeviceDeclarationService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceDeclarationServiceImpl.class);

    private final DeviceDeclarationRepository deviceDeclarationRepository;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean saveDeclaration(UUID organizationId, String identifier, String type,
            Map<String, Object> payload) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.DECLARATION_SAVING,
                identifier);
        // The unique key on organization and identifier keeps one row per declaration.
        Optional<DeviceDeclaration> stored = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                organizationId, identifier);
        boolean changed = isChanged(stored, type, payload);
        if (changed) {
            DeviceDeclaration declaration = findOrCreate(stored, organizationId, identifier);
            declaration.setType(type);
            declaration.setPayload(payload);
            // A new server token is what makes a Mac fetch the declaration again.
            declaration.setServerToken(UUID.randomUUID().toString());
            deviceDeclarationRepository.save(declaration);
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.DECLARATION_SAVED,
                identifier, changed);
        return changed;
    }

    // A new declaration starts as an empty row of the organization; a stored one is updated in place.
    private DeviceDeclaration findOrCreate(Optional<DeviceDeclaration> stored, UUID organizationId,
            String identifier) {
        if (stored.isPresent()) {
            return stored.get();
        }
        return DeviceDeclaration.builder()
                .organizationId(organizationId)
                .identifier(identifier)
                .build();
    }

    // An absent row counts as changed; a stored one only when its type or payload differs, so a repeated
    // save keeps the token and sends no Mac back to the server.
    private boolean isChanged(Optional<DeviceDeclaration> stored, String type, Map<String, Object> payload) {
        if (stored.isEmpty()) {
            return true;
        }
        return !stored.get().getType().equals(type) || !stored.get().getPayload().equals(payload);
    }
}
