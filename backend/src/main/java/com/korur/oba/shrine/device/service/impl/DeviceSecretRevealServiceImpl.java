package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceSecretRevealConstant;
import com.korur.oba.shrine.device.constant.service.DeviceSecretRevealServiceLogConstant;
import com.korur.oba.shrine.device.dto.response.DeviceFileVaultKeyRevealResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceFileVaultKey;
import com.korur.oba.shrine.device.entity.DeviceSecretReveal;
import com.korur.oba.shrine.device.enums.DeviceSecretKind;
import com.korur.oba.shrine.device.mapper.DeviceSecretRevealMapper;
import com.korur.oba.shrine.device.repository.DeviceSecretRevealRepository;
import com.korur.oba.shrine.device.service.DeviceSecretRevealService;
import com.korur.oba.shrine.device.validator.DeviceSecretRevealValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Reveals a Mac's secret to an OWNER under the organization's reveal budget; see
 * {@link DeviceSecretRevealService}.
 *
 * Bigger picture:
 * The audit row and the emails join the reveal's transaction through
 * {@link AuditService#logInCurrentTransaction} and the outbox, so while the reveal lock is held no
 * second pooled connection is needed and a rolled-back reveal leaves no trace that it happened. The
 * opened key is held only in the returned response, never in a log line.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceSecretRevealServiceImpl implements DeviceSecretRevealService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceSecretRevealServiceImpl.class);

    private final DeviceSecretRevealRepository deviceSecretRevealRepository;
    private final DeviceValidator deviceValidator;
    private final DeviceSecretRevealValidator deviceSecretRevealValidator;
    private final DeviceSecretRevealMapper deviceSecretRevealMapper;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final OutboxEventService outboxEventService;
    private final AESEncryptionService aesEncryptionService;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public DeviceFileVaultKeyRevealResponse revealFileVaultKey(User actor, UUID organizationId, UUID deviceId,
            String reason) {
        // Record what was asked; the reason and the key are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceSecretRevealServiceLogConstant.FILEVAULT_KEY_REVEALING, deviceId);
        // Serialise the organization's reveals, so parallel requests cannot all pass one budget.
        deviceSecretRevealRepository.lockReveals(String.format(DeviceSecretRevealConstant.REVEAL_LOCK_KEY,
                organizationId));
        // Then lock the device; a device of another organization answers like a missing one.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // Count the organization's reveals of the last hour, of every kind.
        Instant revealedAt = Instant.now(clock);
        long revealsInWindow = deviceSecretRevealRepository.countByOrganizationIdAndRevealedAtGreaterThanEqual(
                organizationId, revealedAt.minus(DeviceSecretRevealConstant.REVEAL_WINDOW));
        // Above the budget nothing is revealed, recorded or sent.
        deviceSecretRevealValidator.ensureRevealBudgetLeft(revealsInWindow);
        // The device's current key, as the Mac escrowed it.
        DeviceFileVaultKey escrowedKey = deviceSecretRevealValidator.ensureFileVaultKeyEscrowed(organizationId,
                deviceId);
        // Remove the storage wrapping and open the key with the organization's escrow pair.
        String recoveryKey = appleConnectionQueryService.openFileVaultRecoveryKey(organizationId,
                aesEncryptionService.decrypt(escrowedKey.getRecoveryKeyCmsEncrypted()));
        // Only a well-formed key is revealed; anything else is a server fault and nothing is recorded.
        deviceSecretRevealValidator.ensureRecoveryKeyFormat(recoveryKey, deviceId, escrowedKey.getId());
        // Record the reveal; it counts against the budget from now on.
        DeviceSecretReveal reveal = deviceSecretRevealRepository.save(DeviceSecretReveal.builder()
                .organizationId(organizationId)
                .deviceId(deviceId)
                .kind(DeviceSecretKind.FILEVAULT_KEY)
                .revealedByUserId(actor.getId())
                .revealedAt(revealedAt)
                .build());
        // One audit row with the serial and the reason, never the key.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceSecretRevealConstant.AUDIT_ACTION_FILEVAULT_KEY_REVEALED,
                DeviceConstant.AUDIT_ENTITY_TYPE, deviceId, null,
                deviceSecretRevealMapper.toRevealAuditValues(device, reason)));
        // Every active OWNER, the revealer included, so a stolen session is seen by the person it belongs to.
        Set<UUID> ownerIds = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER));
        // One email per OWNER, written in this transaction so it is sent only when the reveal commits.
        List<OutboxCreateDTO> ownerEmails = buildOwnerEmails(ownerIds, actor, device, reason);
        for (OutboxCreateDTO ownerEmail : ownerEmails) {
            outboxEventService.create(ownerEmail);
        }
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceSecretRevealServiceLogConstant.FILEVAULT_KEY_REVEALED,
                deviceId, escrowedKey.getId(), reveal.getId(), ownerEmails.size());
        return deviceSecretRevealMapper.toFileVaultKeyRevealResponse(device, escrowedKey, recoveryKey);
    }

    /**
     * Builds the reveal email of each OWNER.
     *
     * @param ownerIds the active OWNERs of the organization
     * @param actor    the OWNER who revealed the key
     * @param device   the device
     * @param reason   the reason the OWNER gave
     * @return one outbox event per OWNER
     */
    private List<OutboxCreateDTO> buildOwnerEmails(Set<UUID> ownerIds, User actor, Device device, String reason) {
        List<OutboxCreateDTO> ownerEmails = new ArrayList<>();
        for (UUID ownerId : ownerIds) {
            User owner = userQueryService.getUserEntityById(ownerId);
            ownerEmails.add(deviceSecretRevealMapper.toFileVaultKeyRevealedEmail(owner.getEmail(), actor, device,
                    reason));
        }
        return ownerEmails;
    }
}
