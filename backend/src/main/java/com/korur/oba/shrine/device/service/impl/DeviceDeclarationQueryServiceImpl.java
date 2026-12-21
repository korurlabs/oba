package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceDeclarationServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;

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
    private final LoggingService loggingService;

    @Override
    public DeviceSyncTokens getSyncTokens(UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.SYNC_TOKENS_READING);
        List<DeviceDeclaration> declarations =
                deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId);
        DeviceSyncTokens syncTokens = buildSyncTokens(declarations);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceDeclarationServiceLogConstant.SYNC_TOKENS_READ,
                declarations.size());
        return syncTokens;
    }

    // The declarations token is a digest of every identifier with its server token in identifier order, so
    // any new, removed or re-tokened declaration changes it; the timestamp is the newest change.
    private DeviceSyncTokens buildSyncTokens(List<DeviceDeclaration> declarations) {
        MessageDigest digest = createDigest();
        Instant timestamp = Instant.EPOCH;
        for (DeviceDeclaration declaration : declarations) {
            digest.update((declaration.getIdentifier() + "\n" + declaration.getServerToken() + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            if (declaration.getUpdatedAt() != null && declaration.getUpdatedAt().isAfter(timestamp)) {
                timestamp = declaration.getUpdatedAt();
            }
        }
        return new DeviceSyncTokens(HexFormat.of().formatHex(digest.digest()), timestamp);
    }

    private MessageDigest createDigest() {
        try {
            return MessageDigest.getInstance(DeviceDeclarationConstant.TOKEN_DIGEST_ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            // Every Java runtime ships SHA-256, so reaching this is a broken runtime.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    DeviceDeclarationServiceLogConstant.SYNC_TOKENS_FAILED, e);
            throw new InternalServerErrorException(ExceptionInternalError.HASH_COMPUTATION_ERROR);
        }
    }
}
