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
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceDeclarationServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.mapper.DeviceDeclarationMapper;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;
import com.korur.oba.shrine.device.validator.DeviceCheckInValidator;

/**
 * Purpose:
 * Implements {@link DeviceDeclarationQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeviceDeclarationQueryServiceImpl implements DeviceDeclarationQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceDeclarationQueryServiceImpl.class);

    private final DeviceDeclarationRepository deviceDeclarationRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceCheckInValidator deviceCheckInValidator;
    private final DeviceDeclarationMapper deviceDeclarationMapper;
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
    public byte[] answerDeclarativeManagement(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.DECLARATIVE_MANAGEMENT_RECEIVED, principal.enrollmentId(),
                message.endpoint());
        // Ulak never serves a user channel, so a user's declarative management answers 410.
        deviceCheckInValidator.ensureDeviceChannel(message, principal.enrollmentId());
        // Re-read the signer's enrollment; the signature check saw an older state.
        Optional<DeviceEnrollment> storedEnrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        DeviceEnrollment enrollment = deviceCheckInValidator.ensureEnrollmentOfDevice(storedEnrollment, principal,
                message.messageType());
        // Declarative management is turned on for a managed Mac, which is one with an ACTIVE enrollment.
        deviceCheckInValidator.ensureDeclarativeManagementAllowed(enrollment);
        // The organization comes from the verified signer, so a Mac only ever sees its own organization's list.
        List<DeviceDeclaration> declarations =
                deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(principal.organizationId());
        DeviceSyncTokens syncTokens = buildSyncTokens(declarations);
        Object response = buildResponse(message.endpoint(), declarations, syncTokens);
        byte[] body = writeJson(response);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                DeviceDeclarationServiceLogConstant.DECLARATIVE_MANAGEMENT_ANSWERED, enrollment.getId(),
                message.endpoint(), declarations.size());
        return body;
    }

    // The plist reader admits only the two endpoints Ulak answers, so anything but tokens is declaration-items.
    private Object buildResponse(String endpoint, List<DeviceDeclaration> declarations, DeviceSyncTokens syncTokens) {
        if (DeviceDeclarationConstant.ENDPOINT_TOKENS.equals(endpoint)) {
            return deviceDeclarationMapper.toTokensResponse(syncTokens);
        }
        return deviceDeclarationMapper.toItemsResponse(declarations, syncTokens.declarationsToken());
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
