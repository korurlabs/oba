package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.helper.DeviceActionCommandBuilder;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.service.DeviceActionServiceLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceEraseRequest;
import com.korur.oba.shrine.device.dto.request.DeviceLockRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.mapper.DeviceActionMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.service.DeviceActionService;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DeviceActionValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Locks or erases a Mac for an OWNER; see {@link DeviceActionService}.
 *
 * Bigger picture:
 * The destructive-action lock comes first, then the device-row lock, then the budget count, then the
 * writes, so parallel requests of one organization count one after another and at most the budget is
 * queued. The audit row joins the transaction through {@link AuditService#logInCurrentTransaction}, so
 * no second pooled connection is needed while the lock is held and a rolled-back request leaves no row.
 * The email to every OWNER is an outbox event of the same transaction: with no cancel, it is the other
 * OWNERs' only warning that a stolen session queued a lock or a wipe, and a refused or rolled-back
 * request sends none.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Service
@RequiredArgsConstructor
public class DeviceActionServiceImpl implements DeviceActionService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceActionServiceImpl.class);

    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceCommandService deviceCommandService;
    private final DeviceValidator deviceValidator;
    private final DeviceActionValidator deviceActionValidator;
    private final DeviceActionMapper deviceActionMapper;
    private final DeviceActionCommandBuilder deviceActionCommandBuilder;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final OutboxEventService outboxEventService;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public DeviceActionResponse lock(User actor, UUID organizationId, UUID deviceId, DeviceLockRequest request) {
        // Record what was asked; the reason, the message and the PIN are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceActionServiceLogConstant.LOCKING, deviceId);
        // Serialise the organization's locks and erases, so parallel requests cannot all pass one budget.
        deviceCommandRepository.lockDestructiveActions(String.format(DeviceActionConstant.DESTRUCTIVE_ACTION_LOCK_KEY,
                organizationId));
        // Then lock the device; a device of another organization answers like a missing one.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // The OWNER names the Mac a second time, by the serial typed back.
        deviceActionValidator.ensureSerialNumberConfirmed(device, request.serialNumber());
        // Count the organization's locks and erases of the last hour; above the budget nothing is queued.
        Instant requestedAt = Instant.now(clock);
        long actionsInWindow = deviceCommandRepository.countByOrganizationIdAndRequestTypeInAndCreatedAtGreaterThanEqual(
                organizationId, DeviceActionConstant.BUDGET_REQUEST_TYPES,
                requestedAt.minus(DeviceActionConstant.ACTION_WINDOW));
        deviceActionValidator.ensureActionBudgetLeft(actionsInWindow);
        // A fresh PIN, never chosen by a person, and the DeviceLock with the message; the PIN is stored apart.
        String lockPin = deviceActionCommandBuilder.generatePin();
        String commandPlist = deviceActionCommandBuilder.buildDeviceLock(request.message());
        // Queue the lock for the Mac's ACTIVE enrollment, reported as overdue if not run within the deadline.
        DeviceCommand command = deviceCommandService.enqueueDeviceAction(organizationId, deviceId,
                DeviceCommandRequestType.DEVICE_LOCK, commandPlist, lockPin, actor.getId(),
                requestedAt.plus(DeviceActionConstant.ACTION_DEADLINE));
        // One audit row with who, the serial, the command and the reason, never the PIN.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceActionConstant.AUDIT_ACTION_DEVICE_LOCKED, DeviceConstant.AUDIT_ENTITY_TYPE, deviceId, null,
                deviceActionMapper.toAuditValues(device, command, request.reason())));
        // Every active OWNER, the requester included, so a stolen session is seen by the person it belongs to.
        Set<UUID> ownersToWarn = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER));
        // One email per OWNER, written in this transaction so it is sent only when the lock commits.
        int ownerEmailCount = queueOwnerEmails(ownersToWarn, actor, device, EmailTemplateType.DEVICE_LOCK_REQUESTED);
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceActionServiceLogConstant.LOCKED, deviceId,
                command.getCommandUuid(), ownerEmailCount);
        return deviceActionMapper.toResponse(device, command);
    }

    @Override
    @Transactional
    public DeviceActionResponse erase(User actor, UUID organizationId, UUID deviceId, DeviceEraseRequest request) {
        // Record what was asked; the reason and the PIN are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceActionServiceLogConstant.ERASING, deviceId);
        // Serialise the organization's locks and erases, so parallel requests cannot all pass one budget.
        deviceCommandRepository.lockDestructiveActions(String.format(DeviceActionConstant.DESTRUCTIVE_ACTION_LOCK_KEY,
                organizationId));
        // Then lock the device; a device of another organization answers like a missing one.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // The OWNER names the Mac a second time, by the serial typed back.
        deviceActionValidator.ensureSerialNumberConfirmed(device, request.serialNumber());
        // Count the organization's locks and erases of the last hour; above the budget nothing is queued.
        Instant requestedAt = Instant.now(clock);
        long actionsInWindow = deviceCommandRepository.countByOrganizationIdAndRequestTypeInAndCreatedAtGreaterThanEqual(
                organizationId, DeviceActionConstant.BUDGET_REQUEST_TYPES,
                requestedAt.minus(DeviceActionConstant.ACTION_WINDOW));
        deviceActionValidator.ensureActionBudgetLeft(actionsInWindow);
        // A fresh PIN, which an Intel Mac without a T2 chip asks for after the erase; other Macs ignore it.
        String erasePin = deviceActionCommandBuilder.generatePin();
        String commandPlist = deviceActionCommandBuilder.buildEraseDevice();
        // Queue the erase for the Mac's ACTIVE enrollment, reported as overdue if not run within the deadline.
        DeviceCommand command = deviceCommandService.enqueueDeviceAction(organizationId, deviceId,
                DeviceCommandRequestType.ERASE_DEVICE, commandPlist, erasePin, actor.getId(),
                requestedAt.plus(DeviceActionConstant.ACTION_DEADLINE));
        // One audit row with who, the serial, the command and the reason, never the PIN.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceActionConstant.AUDIT_ACTION_DEVICE_ERASED, DeviceConstant.AUDIT_ENTITY_TYPE, deviceId, null,
                deviceActionMapper.toAuditValues(device, command, request.reason())));
        // Every active OWNER, the requester included, so a stolen session is seen by the person it belongs to.
        Set<UUID> ownersToWarn = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER));
        // One email per OWNER, written in this transaction so it is sent only when the erase commits.
        int ownerEmailCount = queueOwnerEmails(ownersToWarn, actor, device, EmailTemplateType.DEVICE_ERASE_REQUESTED);
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceActionServiceLogConstant.ERASED, deviceId,
                command.getCommandUuid(), ownerEmailCount);
        return deviceActionMapper.toResponse(device, command);
    }

    /**
     * Queues the email of each OWNER as an outbox event of the current transaction; it never names the
     * PIN or the reason.
     *
     * @param ownersToWarn the active OWNERs of the organization
     * @param actor        the OWNER who asked for the lock or erase
     * @param device       the device
     * @param templateType DEVICE_LOCK_REQUESTED or DEVICE_ERASE_REQUESTED
     * @return how many emails were queued
     */
    private int queueOwnerEmails(Set<UUID> ownersToWarn, User actor, Device device, EmailTemplateType templateType) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceActionServiceLogConstant.OWNER_EMAILS_QUEUEING,
                device.getId(), templateType, ownersToWarn.size());
        int queuedEmails = 0;
        // Every OWNER gets their own email, so each can tell whether the lock or erase was theirs to expect.
        for (UUID ownerId : ownersToWarn) {
            User owner = userQueryService.getUserEntityById(ownerId);
            outboxEventService.create(deviceActionMapper.toActionRequestedEmail(owner.getEmail(), actor, device,
                    templateType));
            queuedEmails++;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceActionServiceLogConstant.OWNER_EMAILS_QUEUED,
                device.getId(), templateType, queuedEmails);
        return queuedEmails;
    }
}
