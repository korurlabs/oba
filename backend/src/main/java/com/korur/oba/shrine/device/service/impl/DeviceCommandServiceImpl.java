package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.dto.payload.UlakDevicePushPayload;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.constant.service.DeviceCommandServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Stores the MDM commands other features queue for a Mac; see {@link DeviceCommandService}. A command
 * is written QUEUED for the ACTIVE enrollment read under the device-row lock, with an outbox event that
 * pushes the Mac after the commit; nothing is sent inside the transaction.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class DeviceCommandServiceImpl implements DeviceCommandService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCommandServiceImpl.class);

    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final OutboxEventService outboxEventService;
    private final DeviceValidator deviceValidator;
    private final AESEncryptionService aesEncryptionService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeviceCommand enqueue(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist) {
        // Every command takes the one queue path; only a profile command names the profile it acts on.
        return enqueueProfileCommand(organizationId, deviceId, requestType, payloadPlist, null, true);
    }

    @Override
    @Transactional
    public DeviceCommand enqueueProfileCommand(UUID organizationId, UUID deviceId,
            DeviceCommandRequestType requestType, String payloadPlist, String profileIdentifier,
            boolean pushAfterCommit) {
        // A profile command Ulak queues on its own has no requester and no deadline.
        return enqueueRequestedProfileCommand(organizationId, deviceId, requestType, payloadPlist, profileIdentifier,
                null, null, pushAfterCommit);
    }

    @Override
    @Transactional
    public DeviceCommand enqueueRequestedCommand(UUID organizationId, UUID deviceId,
            DeviceCommandRequestType requestType, String payloadPlist, UUID requestedByUserId) {
        // Every command takes the one queue path; this one names who asked and has no deadline.
        return enqueueRequestedProfileCommand(organizationId, deviceId, requestType, payloadPlist, null,
                requestedByUserId, null, true);
    }

    @Override
    @Transactional
    public DeviceCommand enqueueRequestedProfileCommand(UUID organizationId, UUID deviceId,
            DeviceCommandRequestType requestType, String payloadPlist, String profileIdentifier,
            UUID requestedByUserId, Instant deadlineAt, boolean pushAfterCommit) {
        // Record what was asked; the payload is never logged, as it can carry secrets of the Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_QUEUEING,
                deviceId, requestType);
        // Lock the device first, so no parallel change ends its enrollment before the command is stored.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // A command goes to the Mac's current management identity; without one it is refused.
        DeviceEnrollment activeEnrollment = deviceValidator.ensureActiveEnrollment(organizationId, deviceId);
        // The plist is stored only encrypted, so a read of the database reveals no secret of the Mac.
        String encryptedPayload = aesEncryptionService.encrypt(payloadPlist);
        // The command waits in the queue until the Mac fetches it.
        DeviceCommand queuedCommand = buildQueuedCommand(activeEnrollment, requestType, encryptedPayload,
                profileIdentifier);
        // Who asked and the deadline are set before the save, as the requester can never change afterwards.
        queuedCommand.setRequestedByUserId(requestedByUserId);
        queuedCommand.setDeadlineAt(deadlineAt);
        DeviceCommand savedCommand = deviceCommandRepository.save(queuedCommand);
        // Record the queued command by its ids, so the Mac's later answer can be traced to it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_QUEUED,
                savedCommand.getCommandUuid(), deviceId, activeEnrollment.getId(), requestType);
        // Wake the Mac once the command is committed, unless the caller wakes it once after several commands.
        requestPushWhenAsked(organizationId, activeEnrollment.getId(), pushAfterCommit);
        return savedCommand;
    }

    @Override
    @Transactional
    public void requestPush(UUID organizationId, UUID enrollmentId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.PUSH_REQUESTING,
                enrollmentId);
        // The event carries only ids, never the token or magic, and leaves only after the commit.
        UlakDevicePushPayload pushPayload = new UlakDevicePushPayload(organizationId, enrollmentId);
        outboxEventService.create(new OutboxCreateDTO(pushPayload, OutboxEventType.ULAK_DEVICE_PUSH,
                ConnectOutboxSystem.APPLE));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.PUSH_REQUESTED,
                enrollmentId);
    }

    @Override
    @Transactional
    public DeviceCommand enqueueDeviceAction(UUID organizationId, UUID deviceId, DeviceCommandRequestType requestType,
            String payloadPlist, String lockPin, UUID requestedByUserId, Instant deadlineAt) {
        // Record what was asked; the payload and the PIN are never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_QUEUEING,
                deviceId, requestType);
        // Lock the device first, so no parallel change ends its enrollment before the command is stored.
        deviceValidator.ensureDeviceExistsForUpdate(organizationId, deviceId);
        // A lock or erase goes to the Mac's current management identity; without one it is refused.
        DeviceEnrollment activeEnrollment = deviceValidator.ensureActiveEnrollment(organizationId, deviceId);
        // The command waits in the queue until the Mac fetches it; the plist and the PIN are stored encrypted.
        DeviceCommand queuedCommand = buildQueuedCommand(activeEnrollment, requestType,
                aesEncryptionService.encrypt(payloadPlist), null);
        queuedCommand.setLockPinEncrypted(aesEncryptionService.encrypt(lockPin));
        queuedCommand.setRequestedByUserId(requestedByUserId);
        queuedCommand.setDeadlineAt(deadlineAt);
        DeviceCommand savedCommand = deviceCommandRepository.save(queuedCommand);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.COMMAND_QUEUED,
                savedCommand.getCommandUuid(), deviceId, activeEnrollment.getId(), requestType);
        // Wake the Mac once the command is committed.
        requestPush(organizationId, activeEnrollment.getId());
        return savedCommand;
    }

    @Override
    @Transactional
    public boolean clearRejectedPushToken(UUID organizationId, UUID enrollmentId, String rejectedToken) {
        // Record what was asked; the token itself is never logged.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.PUSH_TOKEN_CLEARING,
                enrollmentId);
        // Clear the token only while the enrollment still holds the refused one.
        int clearedRows = deviceEnrollmentRepository.clearPushToken(enrollmentId, organizationId, rejectedToken);
        boolean cleared = clearedRows > 0;
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCommandServiceLogConstant.PUSH_TOKEN_CLEARED,
                enrollmentId, cleared);
        return cleared;
    }

    /**
     * Purpose:
     * Asks for the push of one queued command, unless its caller wakes the Mac once after several commands.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId  the organization that manages the Mac
     * @param enrollmentId    the enrollment the command was queued for
     * @param pushAfterCommit whether the command asks for its own push
     */
    private void requestPushWhenAsked(UUID organizationId, UUID enrollmentId, boolean pushAfterCommit) {
        // A caller that queues several commands on one Mac wakes it itself after the last one.
        if (pushAfterCommit) {
            requestPush(organizationId, enrollmentId);
        }
    }

    /**
     * Purpose:
     * Puts together a new QUEUED command for the enrollment, with a fresh CommandUUID.
     *
     * Bigger picture:
     * The organization and device come from the enrollment, so the command always names the same
     * device and organization as the enrollment it belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param activeEnrollment the enrollment the command is for
     * @param requestType      the kind of command
     * @param encryptedPayload the command plist, already encrypted
     * @param profileIdentifier the profile a profile command acts on; null for other commands
     * @return the unsaved command
     */
    private DeviceCommand buildQueuedCommand(DeviceEnrollment activeEnrollment, DeviceCommandRequestType requestType,
            String encryptedPayload, String profileIdentifier) {
        return DeviceCommand.builder()
                .organizationId(activeEnrollment.getOrganizationId())
                .deviceId(activeEnrollment.getDeviceId())
                .enrollmentId(activeEnrollment.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(requestType)
                .payloadPlistEncrypted(encryptedPayload)
                .profileIdentifier(profileIdentifier)
                .build();
    }
}
