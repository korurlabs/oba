package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.LocalDate;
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
import com.korur.oba.shrine.device.validator.DeviceDeclarationValidator;

/**
 * Purpose:
 * Implements {@link DeviceDeclarationService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceDeclarationServiceImpl implements DeviceDeclarationService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceDeclarationServiceImpl.class);

    private final DeviceDeclarationRepository deviceDeclarationRepository;
    private final DeviceDeclarationValidator deviceDeclarationValidator;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public boolean saveDeclaration(UUID organizationId, String identifier, String type,
            Map<String, Object> payload) {
        // A declaration other than an update enforcement has no deadline.
        return saveDeclaration(organizationId, identifier, type, payload, null);
    }

    @Override
    @Transactional
    public boolean saveDeclaration(UUID organizationId, String identifier, String type,
            Map<String, Object> payload, LocalDate deadlineStartDay) {
        // Record which declaration is saved.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.DECLARATION_SAVING,
                identifier);
        // A type of no known class would be listed to no Mac, so it is refused before it is stored.
        deviceDeclarationValidator.ensureKnownDeclarationClass(type);
        // The unique key on organization and identifier keeps one row per declaration.
        Optional<DeviceDeclaration> stored = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                organizationId, identifier);
        // A repeated save of the same content keeps the server token, so no Mac fetches it again.
        boolean changed = isChanged(stored, type, payload);
        // Only a new or changed declaration is written, with a new server token.
        saveChangedDeclaration(stored, changed, organizationId, identifier, type, payload, deadlineStartDay);
        // Record whether the save changed the declaration.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.DECLARATION_SAVED,
                identifier, changed);
        return changed;
    }

    /**
     * Writes a new or changed declaration with a new server token; an unchanged one is left as it is. A new
     * declaration starts as a row of the organization, a stored one is updated in place.
     */
    private void saveChangedDeclaration(Optional<DeviceDeclaration> stored, boolean changed, UUID organizationId,
            String identifier, String type, Map<String, Object> payload, LocalDate deadlineStartDay) {
        // An unchanged declaration keeps its row and token.
        if (!changed) {
            return;
        }
        DeviceDeclaration declaration;
        // A stored declaration is updated in place, so its row keeps its id and creation time; a new one
        // starts as a row of the organization.
        if (stored.isPresent()) {
            declaration = stored.get();
        } else {
            declaration = DeviceDeclaration.builder()
                    .organizationId(organizationId)
                    .identifier(identifier)
                    .build();
        }
        declaration.setType(type);
        declaration.setPayload(payload);
        declaration.setDeadlineStartDay(deadlineStartDay);
        // A new server token is what makes a Mac fetch the declaration again.
        declaration.setServerToken(UUID.randomUUID().toString());
        deviceDeclarationRepository.save(declaration);
    }

    // An absent row counts as changed; a stored one only when its type or payload differs, so a repeated
    // save keeps the token and sends no Mac back to the server.
    private boolean isChanged(Optional<DeviceDeclaration> stored, String type, Map<String, Object> payload) {
        if (stored.isEmpty()) {
            return true;
        }
        if (!stored.get().getType().equals(type)) {
            return true;
        }
        return !toCanonicalJson(stored.get().getPayload()).equals(toCanonicalJson(payload));
    }

    // jsonb reads a payload back with its own number types and key order (a Long 1 as an Integer), so both
    // sides are compared as JSON trees parsed from their serialized form and equal JSON keeps the token.
    private JsonNode toCanonicalJson(Map<String, Object> payload) {
        return objectMapper.readTree(objectMapper.writeValueAsString(payload));
    }
}
