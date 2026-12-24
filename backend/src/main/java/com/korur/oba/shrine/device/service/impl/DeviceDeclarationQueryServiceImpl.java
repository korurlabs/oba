package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceDeclarationServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceDeclarationSet;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.dto.response.DeviceDeclarationResponse;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.mapper.DeviceDeclarationMapper;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;
import com.korur.oba.shrine.device.validator.DeviceDeclarationValidator;

/**
 * Purpose:
 * Implements {@link DeviceDeclarationQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceDeclarationQueryServiceImpl implements DeviceDeclarationQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceDeclarationQueryServiceImpl.class);

    private final DeviceDeclarationRepository deviceDeclarationRepository;
    private final DeviceDeclarationMapper deviceDeclarationMapper;
    private final DeviceDeclarationValidator deviceDeclarationValidator;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    @Override
    public DeviceSyncTokens getSyncTokens(UUID organizationId) {
        // Record that the organization's sync tokens are read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.SYNC_TOKENS_READING);
        // Read the organization's declarations in identifier order, the order the token is computed in.
        List<DeviceDeclaration> declarations =
                deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId);
        // Derive the token a Mac compares to learn whether any declaration changed.
        DeviceSyncTokens syncTokens = buildSyncTokens(declarations);
        // Record how many declarations the tokens cover.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.SYNC_TOKENS_READ,
                declarations.size());
        return syncTokens;
    }

    @Override
    public Optional<DeviceDeclaration> findAppliedUpdateEnforcement(UUID organizationId) {
        // Record that the organization's update enforcement is looked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.UPDATE_ENFORCEMENT_FINDING);
        // Read the stored enforcement, in the organization only.
        Optional<DeviceDeclaration> storedEnforcement = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                organizationId, DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER);
        // Read the stored activation, which decides whether the Macs apply the enforcement.
        Optional<DeviceDeclaration> activation = deviceDeclarationRepository.findByOrganizationIdAndIdentifier(
                organizationId, DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER);
        // Keep the enforcement only while the activation names it, as a Mac applies nothing else.
        Optional<DeviceDeclaration> appliedEnforcement = selectAppliedEnforcement(storedEnforcement, activation);
        // Record whether the organization has an enforcement and whether its Macs apply it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.UPDATE_ENFORCEMENT_FOUND, storedEnforcement.isPresent(),
                appliedEnforcement.isPresent());
        return appliedEnforcement;
    }

    @Override
    public byte[] buildDeclarativeManagementAnswer(UUID organizationId, String endpoint) {
        // Record which endpoint is answered.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.DECLARATIVE_MANAGEMENT_ANSWER_BUILDING, endpoint);
        // Read the organization's declarations in identifier order, the order the token is computed in.
        List<DeviceDeclaration> declarations =
                deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId);
        // Derive the token a Mac compares to learn whether any declaration changed.
        DeviceSyncTokens syncTokens = buildSyncTokens(declarations);
        // Put together the answer of the endpoint the Mac asked for.
        Object response = buildResponse(endpoint, new DeviceDeclarationSet(declarations, syncTokens));
        // The Mac reads the answer as JSON.
        byte[] body = writeJson(response);
        // Record how many declarations the answer covers.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.DECLARATIVE_MANAGEMENT_ANSWER_BUILT, endpoint,
                declarations.size());
        return body;
    }

    @Override
    public byte[] buildDeclarationAnswer(UUID organizationId, String endpoint) {
        // Record which declaration is asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.DECLARATION_ANSWER_BUILDING, endpoint);
        // The endpoint names the class and then the identifier, which may itself hold the separator.
        String[] segments = endpoint.split(DeviceDeclarationConstant.ENDPOINT_SEPARATOR, 3);
        // Read the organization's declaration with that identifier.
        Optional<DeviceDeclaration> storedDeclaration =
                deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId, segments[2]);
        // Only a declaration of the class the Mac names is served; any other answers 404.
        DeviceDeclaration declaration =
                deviceDeclarationValidator.ensureDeclarationServed(storedDeclaration, segments[1], segments[2]);
        // Put together the declaration in Apple's shape.
        DeviceDeclarationResponse response = deviceDeclarationMapper.toDeclarationResponse(declaration);
        // The Mac reads the answer as JSON.
        byte[] body = writeJson(response);
        // Record which declaration was served.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.DECLARATION_ANSWER_BUILT, endpoint, declaration.getType());
        return body;
    }

    // A Mac applies a configuration only while an activation names it under its standard configurations, so a
    // stored enforcement the activation leaves out, or one without an activation, applies to no Mac.
    private Optional<DeviceDeclaration> selectAppliedEnforcement(Optional<DeviceDeclaration> storedEnforcement,
            Optional<DeviceDeclaration> activation) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STEP_STARTING,
                "selectAppliedEnforcement");
        Optional<DeviceDeclaration> appliedEnforcement = Optional.empty();
        if (storedEnforcement.isPresent() && activation.isPresent()
                && activation.get().getPayload().get(DeviceUpdateDeclarationConstant.KEY_STANDARD_CONFIGURATIONS)
                        instanceof List<?> configurations
                && configurations.contains(DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER)) {
            appliedEnforcement = storedEnforcement;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.STEP_FINISHED,
                "selectAppliedEnforcement");
        return appliedEnforcement;
    }

    // The check-in service sends only tokens and declaration-items here, so anything but tokens is
    // declaration-items.
    private Object buildResponse(String endpoint, DeviceDeclarationSet declarationSet) {
        if (DeviceDeclarationConstant.ENDPOINT_TOKENS.equals(endpoint)) {
            return deviceDeclarationMapper.toTokensResponse(declarationSet.syncTokens());
        }
        return deviceDeclarationMapper.toItemsResponse(declarationSet);
    }

    // The declarations token is a digest of every identifier with its server token in identifier order, so
    // any new, removed or re-tokened declaration changes it; the timestamp is the newest change.
    private DeviceSyncTokens buildSyncTokens(List<DeviceDeclaration> declarations) {
        MessageDigest digest;
        // Every Java runtime ships SHA-256, so a missing algorithm is a broken runtime.
        try {
            digest = MessageDigest.getInstance(DeviceDeclarationConstant.TOKEN_DIGEST_ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceDeclarationServiceLogConstant.SYNC_TOKENS_FAILED, e);
            throw new InternalServerErrorException(ExceptionInternalError.HASH_COMPUTATION_ERROR);
        }
        Instant timestamp = Instant.EPOCH;
        // Add every declaration to the digest and keep the newest change as the timestamp.
        for (DeviceDeclaration declaration : declarations) {
            digest.update((declaration.getIdentifier() + "\n" + declaration.getServerToken() + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            // A row without an update time does not move the timestamp.
            if (declaration.getUpdatedAt() != null && declaration.getUpdatedAt().isAfter(timestamp)) {
                timestamp = declaration.getUpdatedAt();
            }
        }
        return new DeviceSyncTokens(HexFormat.of().formatHex(digest.digest()), timestamp);
    }

    private byte[] writeJson(Object response) {
        try {
            return objectMapper.writeValueAsBytes(response);
        } catch (JacksonException e) {
            // The response is built from plain records of strings, so only a server fault ends here.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceDeclarationServiceLogConstant.RESPONSE_WRITE_FAILED, e);
            throw new InternalServerErrorException(ExceptionInternalError.JSON_SERIALIZATION);
        }
    }
}
