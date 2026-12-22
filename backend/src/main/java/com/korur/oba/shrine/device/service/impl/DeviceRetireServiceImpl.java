package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import com.dd.plist.NSDictionary;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.constant.EnrollmentProfileConstant;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceActionConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceProfileConstant;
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
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceRetireService;
import com.korur.oba.shrine.device.validator.DeviceActionValidator;
import com.korur.oba.shrine.device.validator.DeviceRetireValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Retires a Mac for an OWNER; see {@link DeviceRetireService}.
 *
 * Bigger picture:
 * A retirement takes the same locks in the same order as a lock or an erase: the organization's
 * destructive-action lock, then the device-row lock, then the budget count, then the writes, so parallel
 * requests of one organization count one after another. Its removal is the only RemoveProfile with a
 * deadline, which is how the budget tells it from the removal of a baseline profile. The audit row joins
 * the transaction, so a rolled-back request leaves none.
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

    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceCommandService deviceCommandService;
    private final DeviceValidator deviceValidator;
    private final DeviceActionValidator deviceActionValidator;
    private final DeviceRetireValidator deviceRetireValidator;
    private final DeviceActionMapper deviceActionMapper;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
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
        String commandPlist = buildRemoveEnrollmentProfile(deviceId);
        DeviceCommand command = deviceCommandService.enqueueProfileCommand(organizationId, deviceId,
                DeviceCommandRequestType.REMOVE_PROFILE, commandPlist, EnrollmentProfileConstant.PROFILE_IDENTIFIER);
        // The stored command records who asked and gets the deadline that marks it as a retirement; it is
        // managed, so both are written with the transaction.
        command.setRequestedByUserId(actor.getId());
        command.setDeadlineAt(requestedAt.plus(DeviceActionConstant.ACTION_DEADLINE));
        // Keep the owner as it was, for the audit row.
        Map<String, Object> oldValues = deviceActionMapper.toRetirementOldValues(device);
        // The person no longer uses the Mac, so the owner link ends now.
        device.setOwnerUserId(null);
        // One audit row with who, the former owner, the serial, the command and the reason.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(organizationId, actor.getId(),
                DeviceRetireConstant.AUDIT_ACTION_DEVICE_RETIRED, DeviceConstant.AUDIT_ENTITY_TYPE, deviceId,
                oldValues, deviceActionMapper.toAuditValues(device, command, request.reason())));
        // Record the business event with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.RETIRE_QUEUED, deviceId,
                command.getCommandUuid());
        return deviceActionMapper.toResponse(device, command);
    }

    /**
     * Builds the RemoveProfile command for the Ulak enrollment profile, found by its PayloadIdentifier.
     *
     * @param deviceId the device the command is for
     * @return the Command dictionary as an XML property list
     */
    private String buildRemoveEnrollmentProfile(UUID deviceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.STEP_STARTING,
                "buildRemoveEnrollmentProfile", deviceId);
        NSDictionary command = new NSDictionary();
        command.put(DeviceProfileConstant.KEY_REQUEST_TYPE, DeviceProfileConstant.REQUEST_TYPE_REMOVE_PROFILE);
        command.put(DeviceProfileConstant.KEY_IDENTIFIER, EnrollmentProfileConstant.PROFILE_IDENTIFIER);
        String commandPlist = command.toXMLPropertyList();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceRetireServiceLogConstant.STEP_FINISHED,
                "buildRemoveEnrollmentProfile", deviceId);
        return commandPlist;
    }
}
