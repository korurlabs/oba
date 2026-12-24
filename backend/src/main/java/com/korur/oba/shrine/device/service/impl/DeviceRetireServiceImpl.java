package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant;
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
import com.korur.oba.shrine.device.constant.DeviceRetireConstant;
import com.korur.oba.shrine.device.constant.service.DeviceRetireServiceLogConstant;
import com.korur.oba.shrine.device.dto.request.DeviceRetireRequest;
import com.korur.oba.shrine.device.dto.response.DeviceActionResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.mapper.DeviceActionMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceRetireService;
import com.korur.oba.shrine.device.validator.DeviceActionValidator;
import com.korur.oba.shrine.device.validator.DeviceRetireValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Retires a Mac for an OWNER and finishes the retirement when the Mac leaves management; see
 * {@link DeviceRetireService}.
 *
 * Bigger picture:
 * A retirement takes the same locks in the same order as a lock or an erase: the organization's
 * destructive-action lock, then the device-row lock, then the budget count, then the writes, so parallel
 * requests of one organization count one after another. Its removal is the only RemoveProfile with a
 * deadline, which is how the budget, the CheckOut and the acknowledgement tell it from the removal of a
 * baseline profile. The audit row and the OWNER emails join the transaction, so a rolled-back request
 * leaves neither.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceRetireServiceImpl implements DeviceRetireService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceRetireServiceImpl.class);

    private final DeviceRepository deviceRepository;
    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceCommandService deviceCommandService;
    private final DeviceValidator deviceValidator;
    private final DeviceActionValidator deviceActionValidator;
    private final DeviceRetireValidator deviceRetireValidator;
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
    public DeviceActionResponse retire(User actor, UUID organizationId, UUID deviceId, DeviceRetireRequest request) {
        // Record what was asked; the serial and the reason are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.RETIRING, deviceId);
        // Serialise the organization's destructive actions, so parallel requests cannot all pass one budget.
        deviceCommandRepository.lockDestructiveActions(String.format(DeviceActionConstant.DESTRUCTIVE_ACTION_LOCK_KEY,
                organizationId));
        // Then lock the device; a device of another organization answers like a missing one.
        Device device = deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // The OWNER names the Mac a second time, by the serial typed back.
        deviceActionValidator.ensureSerialNumberConfirmed(device, request.serialNumber());
        // Only a managed Mac can be asked to remove its enrollment profile.
        DeviceEnrollment activeEnrollment = deviceValidator.ensureActiveEnrollment(organizationId, deviceId);
        // A Mac already being retired is not asked twice.
        boolean retirementAsked = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndDeadlineAtIsNotNullAndStatusIn(
                activeEnrollment.getId(), DeviceCommandRequestType.REMOVE_PROFILE,
                DeviceRetireConstant.RETIREMENT_ASKED_STATUSES);
        deviceRetireValidator.ensureNoRetirementInProgress(deviceId, retirementAsked);
        // Count the organization's retirements and forced deactivations of the last hour against their budget.
        Instant requestedAt = Instant.now(clock);
        Instant windowStart = requestedAt.minus(DeviceActionConstant.ACTION_WINDOW);
        long retirementsInWindow = deviceCommandRepository
                .countByOrganizationIdAndRequestTypeAndDeadlineAtIsNotNullAndCreatedAtGreaterThanEqual(organizationId,
                        DeviceCommandRequestType.REMOVE_PROFILE, windowStart);
        long forcedInWindow = deviceEnrollmentRepository.countByOrganizationIdAndDeactivationReasonAndDeactivatedAtGreaterThanEqual(
                organizationId, DeviceDeactivationReason.FORCED, windowStart);
        deviceRetireValidator.ensureRetireBudgetLeft(retirementsInWindow + forcedInWindow);
        // The Mac removes the enrollment profile, and with it every profile Ulak installed.
        String commandPlist = deviceActionCommandBuilder.buildRemoveProfile(EnrollmentProfileConstant.PROFILE_IDENTIFIER);
        // The command is stored with who asked and the deadline that marks it as a retirement.
        DeviceCommand command = deviceCommandService.enqueueRequestedProfileCommand(organizationId, deviceId,
                DeviceCommandRequestType.REMOVE_PROFILE, commandPlist, EnrollmentProfileConstant.PROFILE_IDENTIFIER,
                actor.getId(), requestedAt.plus(DeviceActionConstant.ACTION_DEADLINE), true);
        // Keep the owner as it was, for the audit row.
        Map<String, Object> oldValues = deviceActionMapper.toRetirementOldValues(device);
        // The person no longer uses the Mac, so the owner link ends now.
        device.setOwnerUserId(null);
        // One audit row with who, the former owner, the serial, the command and the reason.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceRetireConstant.AUDIT_ACTION_DEVICE_RETIRED, DeviceConstant.AUDIT_ENTITY_TYPE, deviceId,
                oldValues, deviceActionMapper.toAuditValues(device, command, request.reason())));
        // Every active OWNER, the requester included, so a stolen session is seen by the person it belongs to.
        Set<UUID> ownersToWarn = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER));
        // One email per OWNER, written in this transaction so it is sent only when the retirement commits.
        int ownerEmailCount = queueOwnerEmails(ownersToWarn, actor, device);
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.RETIRE_QUEUED, deviceId,
                command.getCommandUuid(), ownerEmailCount);
        return deviceActionMapper.toResponse(device, command);
    }

    @Override
    @Transactional
    public boolean finishRetirement(Device device, UUID enrollmentId) {
        // Record which ended enrollment is checked for a retirement.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.RETIREMENT_FINISHING,
                device.getId(), enrollmentId);
        // Whether the OWNER asked to retire the Mac under the enrollment whose management ended.
        boolean retirementAsked = deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndDeadlineAtIsNotNullAndStatusIn(
                enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE, DeviceRetireConstant.RETIREMENT_ASKED_STATUSES);
        // A retired Mac leaves the device list; any other Mac stays listed as UNENROLLED.
        boolean retired = deleteRetiredDevice(device, retirementAsked);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.RETIREMENT_FINISHED,
                device.getId(), retired);
        return retired;
    }

    /**
     * Queues the email of each OWNER as an outbox event of the current transaction; it never names the
     * reason.
     *
     * @param ownersToWarn the active OWNERs of the organization
     * @param actor        the OWNER who asked for the retirement
     * @param device       the device
     * @return how many emails were queued
     */
    private int queueOwnerEmails(Set<UUID> ownersToWarn, User actor, Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.STEP_STARTING,
                "queueOwnerEmails", device.getId());
        int queuedEmails = 0;
        // Every OWNER gets their own email, so each can tell whether the retirement was theirs to expect.
        for (UUID ownerId : ownersToWarn) {
            User owner = userQueryService.getUserEntityById(ownerId);
            outboxEventService.create(deviceActionMapper.toActionRequestedEmail(owner.getEmail(), actor, device,
                    EmailTemplateType.DEVICE_RETIRE_REQUESTED));
            queuedEmails++;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.STEP_FINISHED,
                "queueOwnerEmails", device.getId());
        return queuedEmails;
    }

    /**
     * Soft deletes the device when it was being retired. Its UNENROLLED status and last check-in are
     * written first, because the soft delete only marks the row deleted and a deleted entity takes no
     * further change, so the record the organization keeps shows how management ended.
     *
     * @param device          the locked device, already marked UNENROLLED as its management ended
     * @param retirementAsked whether the OWNER asked to retire the Mac
     * @return true when the device was deleted
     */
    private boolean deleteRetiredDevice(Device device, boolean retirementAsked) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.STEP_STARTING,
                "deleteRetiredDevice", device.getId());
        boolean deleted = false;
        // Only a Mac the OWNER asked to retire leaves the list.
        if (retirementAsked) {
            deviceRepository.saveAndFlush(device);
            deviceRepository.delete(device);
            deleted = true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.STEP_FINISHED,
                "deleteRetiredDevice", device.getId());
        return deleted;
    }
}
