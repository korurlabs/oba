package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleMdmConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceCheckInConstant;
import com.korur.oba.shrine.device.constant.service.DeviceCheckInServiceLogConstant;
import com.korur.oba.shrine.device.constant.validator.DeviceCheckInValidatorLogConstant;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceEnrollmentMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCheckInService;
import com.korur.oba.shrine.device.validator.DeviceCheckInValidator;

/**
 * Purpose:
 * The enrollment state machine of a Mac's check-in; see {@link DeviceCheckInService}.
 *
 * Bigger picture:
 * Authenticate moves a PENDING enrollment to AUTHENTICATED when the Mac reports the serial number and
 * UDID it attested at issuance. The first TokenUpdate makes it ACTIVE and only then ends the Mac's
 * older ACTIVE enrollment, so the old certificate keeps working until the new one is proven in use. A
 * renewal may skip Authenticate: its first message promotes it when the enrollment it renews is still
 * ACTIVE and names the same Mac. CheckOut ends the ACTIVE enrollment, voids every enrollment that never
 * became ACTIVE and cancels the enrollment's open commands, so nothing acts on the Mac afterwards.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceCheckInServiceImpl implements DeviceCheckInService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCheckInServiceImpl.class);
    // A command still waiting for the Mac's answer.
    private static final List<DeviceCommandStatus> OPEN_COMMAND_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);
    // A lock or an erase must reach a stolen Mac even after it enrolls again, so these follow the new enrollment.
    private static final List<DeviceCommandRequestType> COMMANDS_KEPT_ON_REPLACE =
            List.of(DeviceCommandRequestType.DEVICE_LOCK, DeviceCommandRequestType.ERASE_DEVICE);
    // An enrollment that has not become ACTIVE yet and is voided when the Mac's management ends.
    private static final List<DeviceEnrollmentStatus> UNPROMOTED_STATUSES =
            List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED);

    private final DeviceRepository deviceRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    private final DeviceEnrollmentMapper deviceEnrollmentMapper;
    private final DeviceCheckInValidator deviceCheckInValidator;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void checkIn(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        DeviceCheckInMessageType messageType = message.messageType();
        // Record what was asked by ids only; the message carries the Mac's push secrets.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_RECEIVED,
                principal.enrollmentId(), messageType);
        // Ulak never serves a user channel, so such a message changes nothing.
        boolean userChannel = messageType == DeviceCheckInMessageType.USER_AUTHENTICATE || message.userChannel();
        deviceCheckInValidator.ensureDeviceChannel(userChannel, principal.enrollmentId(), messageType);
        // Authenticate and TokenUpdate name the push topic, which must be the connection's own.
        if (messageType != DeviceCheckInMessageType.CHECK_OUT) {
            ensureConnectionTopic(principal, message);
        }
        // Lock the device first, so no two transitions of one Mac interleave.
        Device device = lockDevice(principal, messageType);
        // Re-read the signer's enrollment under the lock; the signature check saw an older state.
        DeviceEnrollment enrollment = readEnrollment(principal, messageType);
        Instant now = Instant.now();
        if (messageType == DeviceCheckInMessageType.AUTHENTICATE) {
            authenticate(device, enrollment, message, now);
        } else if (messageType == DeviceCheckInMessageType.TOKEN_UPDATE) {
            updateToken(device, enrollment, message, now);
        } else {
            checkOut(device, enrollment, now);
        }
        device.setLastCheckInAt(now);
        // Record the outcome by ids and the new status only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_HANDLED,
                enrollment.getId(), messageType, enrollment.getStatus());
    }

    /**
     * Purpose:
     * Refuses a message whose push topic is not the topic of the path connection's push certificate.
     *
     * Bigger picture:
     * A Mac enrolled under the connection listens on that topic; another topic means a profile of
     * another push certificate, which Ulak could never reach.
     *
     * @param principal the verified signer
     * @param message   the message
     */
    private void ensureConnectionTopic(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        Optional<AppleMdmConnection> connection = appleConnectionQueryService.findMdmConnection(
                principal.connectionId());
        boolean topicMatches = connection.isPresent() && connection.get().apnsTopic() != null
                && connection.get().apnsTopic().equals(message.topic());
        deviceCheckInValidator.ensureRule(topicMatches, principal.enrollmentId(), message.messageType(),
                DeviceCheckInValidatorLogConstant.RULE_TOPIC);
    }

    /**
     * Purpose:
     * Locks the signer's device row, or refuses with 401 when the device is gone.
     *
     * @param principal   the verified signer
     * @param messageType the kind of message
     * @return the locked device
     */
    private Device lockDevice(UlakDevicePrincipal principal, DeviceCheckInMessageType messageType) {
        Optional<Device> device = deviceRepository.findByIdAndOrganizationIdForUpdate(principal.deviceId(),
                principal.organizationId());
        deviceCheckInValidator.ensureRule(device.isPresent(), principal.enrollmentId(), messageType,
                DeviceCheckInValidatorLogConstant.RULE_DEVICE_MISSING);
        return device.get();
    }

    /**
     * Purpose:
     * Reads the signer's enrollment, or refuses with 401 when it is gone, of another device or INACTIVE.
     *
     * Bigger picture:
     * An INACTIVE enrollment never changes state again, so its certificate is refused even if it
     * signed validly.
     *
     * @param principal   the verified signer
     * @param messageType the kind of message
     * @return the enrollment
     */
    private DeviceEnrollment readEnrollment(UlakDevicePrincipal principal, DeviceCheckInMessageType messageType) {
        Optional<DeviceEnrollment> enrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        boolean usable = enrollment.isPresent() && enrollment.get().getDeviceId().equals(principal.deviceId())
                && enrollment.get().getStatus() != DeviceEnrollmentStatus.INACTIVE;
        deviceCheckInValidator.ensureRule(usable, principal.enrollmentId(), messageType,
                DeviceCheckInValidatorLogConstant.RULE_ENROLLMENT_MISSING);
        return enrollment.get();
    }

    /**
     * Purpose:
     * Accepts Authenticate on a PENDING enrollment whose attested serial number and UDID the Mac
     * reports, and records what the Mac says about itself.
     *
     * @param device     the locked device
     * @param enrollment the signer's enrollment
     * @param message    the Authenticate message
     * @param now        the time of the check-in
     */
    private void authenticate(Device device, DeviceEnrollment enrollment, DeviceCheckInMessage message,
            Instant now) {
        DeviceCheckInMessageType messageType = message.messageType();
        // Only an enrollment the Mac has not presented itself for yet takes Authenticate.
        deviceCheckInValidator.ensureRule(enrollment.getStatus() == DeviceEnrollmentStatus.PENDING,
                enrollment.getId(), messageType, DeviceCheckInValidatorLogConstant.RULE_STATUS);
        // The Mac must be the one that attested at issuance.
        boolean sameIdentity = enrollment.getAttestedSerialNumber().equals(message.serialNumber())
                && enrollment.getAttestedUdid().equals(message.udid());
        deviceCheckInValidator.ensureRule(sameIdentity, enrollment.getId(), messageType,
                DeviceCheckInValidatorLogConstant.RULE_IDENTITY);
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        enrollment.setStatus(DeviceEnrollmentStatus.AUTHENTICATED);
        // What the Mac reports about itself is shown on its device page.
        updateDeviceDetails(device, message);
        writeAudit(enrollment, DeviceCheckInConstant.AUDIT_ACTION_AUTHENTICATED, oldValues);
    }

    /**
     * Purpose:
     * Stores the push token, push magic and topic of a TokenUpdate, first promoting the enrollment
     * when it is not ACTIVE yet.
     *
     * Bigger picture:
     * A Mac sends TokenUpdate again whenever its token changes and after a cleared token, so every
     * TokenUpdate overwrites the stored values. A first enrollment must be AUTHENTICATED to promote; a
     * renewal may promote from PENDING.
     *
     * @param device     the locked device
     * @param enrollment the signer's enrollment
     * @param message    the TokenUpdate message
     * @param now        the time of the check-in
     */
    private void updateToken(Device device, DeviceEnrollment enrollment, DeviceCheckInMessage message,
            Instant now) {
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE) {
            boolean promotable = enrollment.getRenewsEnrollmentId() != null
                    || enrollment.getStatus() == DeviceEnrollmentStatus.AUTHENTICATED;
            deviceCheckInValidator.ensureRule(promotable, enrollment.getId(), message.messageType(),
                    DeviceCheckInValidatorLogConstant.RULE_STATUS);
            promote(device, enrollment, message.messageType(), now);
        }
        enrollment.setPushTopic(message.topic());
        enrollment.setPushToken(message.pushToken());
        enrollment.setPushMagic(message.pushMagic());
        enrollment.setAwaitingConfiguration(message.awaitingConfiguration());
    }

    /**
     * Purpose:
     * Ends the Mac's management after it reports that its management profile was removed.
     *
     * Bigger picture:
     * A renewal that has not been promoted yet is promoted first, so the CheckOut ends the identity the
     * Mac uses and the renewed one with it. The device keeps its row and history as UNENROLLED.
     *
     * @param device     the locked device
     * @param enrollment the signer's enrollment
     * @param now        the time of the check-in
     */
    private void checkOut(Device device, DeviceEnrollment enrollment, Instant now) {
        DeviceCheckInMessageType messageType = DeviceCheckInMessageType.CHECK_OUT;
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE) {
            // Only a renewal reaches ACTIVE on a message other than TokenUpdate.
            deviceCheckInValidator.ensureRule(enrollment.getRenewsEnrollmentId() != null, enrollment.getId(),
                    messageType, DeviceCheckInValidatorLogConstant.RULE_STATUS);
            promote(device, enrollment, messageType, now);
        }
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        deactivate(enrollment, DeviceDeactivationReason.CHECKED_OUT, now);
        // Nothing may promote after management ended.
        List<DeviceEnrollment> unpromoted = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(
                device.getId(), device.getOrganizationId(), UNPROMOTED_STATUSES);
        for (DeviceEnrollment voided : unpromoted) {
            deactivate(voided, DeviceDeactivationReason.VOIDED, now);
        }
        deviceEnrollmentRequestRepository.expireOpenRequests(device.getOrganizationId(), device.getSerialNumber(),
                now);
        // Commands of the ended enrollment can never be answered.
        int canceled = deviceCommandRepository.cancelOpenCommands(enrollment.getId(), OPEN_COMMAND_STATUSES,
                DeviceCommandStatus.CANCELED, now);
        device.setStatus(DeviceStatus.UNENROLLED);
        writeAudit(enrollment, DeviceCheckInConstant.AUDIT_ACTION_CHECKED_OUT, oldValues);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.ENROLLMENT_CHECKED_OUT,
                enrollment.getId(), unpromoted.size(), canceled);
    }

    /**
     * Purpose:
     * Makes the enrollment the Mac's ACTIVE one and ends the ACTIVE one before it.
     *
     * Bigger picture:
     * The older enrollment is written INACTIVE and flushed before the new one becomes ACTIVE, because
     * the database allows one ACTIVE enrollment per device. A renewal requires the enrollment it renews
     * to be that ACTIVE one, attested by the same Mac, and takes over all its open commands and, when the
     * promoting message is not a TokenUpdate, its push values. Enrolling again moves only an open lock
     * or erase to the new enrollment and cancels the old enrollment's other commands.
     *
     * @param device      the locked device
     * @param enrollment  the enrollment to promote
     * @param messageType the promoting message
     * @param now         the time of the check-in
     */
    private void promote(Device device, DeviceEnrollment enrollment, DeviceCheckInMessageType messageType,
            Instant now) {
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        Optional<DeviceEnrollment> previous = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(
                device.getId(), device.getOrganizationId(), DeviceEnrollmentStatus.ACTIVE);
        boolean renewal = enrollment.getRenewsEnrollmentId() != null;
        if (renewal) {
            ensureRenewsActiveEnrollment(device, enrollment, previous, messageType);
        }
        UUID previousId = null;
        DeviceDeactivationReason reason = DeviceDeactivationReason.REPLACED;
        if (previous.isPresent()) {
            DeviceEnrollment ended = previous.get();
            previousId = ended.getId();
            if (renewal) {
                reason = DeviceDeactivationReason.RENEWED;
                copyPushValues(ended, enrollment, messageType);
            }
            deactivate(ended, reason, now);
            deviceEnrollmentRepository.saveAndFlush(ended);
            moveCommands(previousId, enrollment.getId(), renewal, now);
        }
        enrollment.setStatus(DeviceEnrollmentStatus.ACTIVE);
        enrollment.setEnrolledAt(now);
        // The device follows its newest ACTIVE enrollment.
        device.setStatus(DeviceStatus.ENROLLED);
        writeAudit(enrollment, DeviceCheckInConstant.AUDIT_ACTION_ACTIVATED, oldValues);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.ENROLLMENT_PROMOTED,
                enrollment.getId(), previousId, reason);
    }

    /**
     * Purpose:
     * Refuses a renewal whose renewed enrollment is not the device's ACTIVE one or was attested by
     * another Mac.
     *
     * @param device      the locked device
     * @param enrollment  the renewal
     * @param previous    the device's ACTIVE enrollment, if any
     * @param messageType the promoting message
     */
    private void ensureRenewsActiveEnrollment(Device device, DeviceEnrollment enrollment,
            Optional<DeviceEnrollment> previous, DeviceCheckInMessageType messageType) {
        boolean renewsActive = previous.isPresent()
                && previous.get().getId().equals(enrollment.getRenewsEnrollmentId())
                && previous.get().getAttestedSerialNumber().equals(enrollment.getAttestedSerialNumber())
                && previous.get().getAttestedUdid().equals(enrollment.getAttestedUdid())
                && Objects.equals(device.getSerialNumber(), enrollment.getAttestedSerialNumber());
        deviceCheckInValidator.ensureRule(renewsActive, enrollment.getId(), messageType,
                DeviceCheckInValidatorLogConstant.RULE_RENEWED_ENROLLMENT);
    }

    /**
     * Purpose:
     * Gives a renewal promoted by a message other than TokenUpdate the push values of the enrollment
     * it renews, so the Mac stays reachable before it sends its next TokenUpdate.
     *
     * @param renewed     the renewed enrollment
     * @param renewal     the renewal being promoted
     * @param messageType the promoting message
     */
    private static void copyPushValues(DeviceEnrollment renewed, DeviceEnrollment renewal,
            DeviceCheckInMessageType messageType) {
        if (messageType == DeviceCheckInMessageType.TOKEN_UPDATE) {
            return;
        }
        renewal.setPushTopic(renewed.getPushTopic());
        renewal.setPushToken(renewed.getPushToken());
        renewal.setPushMagic(renewed.getPushMagic());
        renewal.setBootstrapTokenEncrypted(renewed.getBootstrapTokenEncrypted());
    }

    /**
     * Purpose:
     * Moves the ended enrollment's commands to the promoted one, as renewal or re-enrollment requires.
     *
     * @param fromEnrollmentId the ended enrollment
     * @param toEnrollmentId   the promoted enrollment
     * @param renewal          whether the promoted enrollment renews the ended one
     * @param now              the time of the check-in
     */
    private void moveCommands(UUID fromEnrollmentId, UUID toEnrollmentId, boolean renewal, Instant now) {
        if (renewal) {
            deviceCommandRepository.moveRenewedCommands(fromEnrollmentId, toEnrollmentId, OPEN_COMMAND_STATUSES,
                    DeviceCommandStatus.EXPIRED, now);
            return;
        }
        deviceCommandRepository.moveOpenCommands(fromEnrollmentId, toEnrollmentId, OPEN_COMMAND_STATUSES,
                COMMANDS_KEPT_ON_REPLACE, now);
        deviceCommandRepository.cancelOpenCommands(fromEnrollmentId, OPEN_COMMAND_STATUSES,
                DeviceCommandStatus.CANCELED, now);
    }

    /**
     * Purpose:
     * Sets an enrollment INACTIVE with its reason.
     *
     * @param enrollment the enrollment
     * @param reason     why it ends
     * @param now        the time of the change
     */
    private static void deactivate(DeviceEnrollment enrollment, DeviceDeactivationReason reason, Instant now) {
        enrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
        enrollment.setDeactivationReason(reason);
        enrollment.setDeactivatedAt(now);
    }

    /**
     * Purpose:
     * Records the model, macOS version and name an Authenticate reports, where the Mac sent them.
     *
     * @param device  the locked device
     * @param message the Authenticate message
     */
    private static void updateDeviceDetails(Device device, DeviceCheckInMessage message) {
        if (message.model() != null) {
            device.setModel(message.model());
        }
        if (message.osVersion() != null) {
            device.setOsVersion(message.osVersion());
        }
        if (message.osBuild() != null) {
            device.setOsBuild(message.osBuild());
        }
        if (message.deviceName() != null) {
            device.setName(message.deviceName());
        }
    }

    /**
     * Purpose:
     * Writes the audit row of an enrollment transition in the check-in's transaction; a Mac has no user,
     * so the row has no actor.
     *
     * @param enrollment the enrollment after the transition
     * @param action     the audit action
     * @param oldValues  the enrollment's audit values before the transition
     */
    private void writeAudit(DeviceEnrollment enrollment, String action, Map<String, Object> oldValues) {
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(enrollment.getOrganizationId(), null, action,
                DeviceCheckInConstant.AUDIT_ENTITY_TYPE, enrollment.getId(), oldValues,
                deviceEnrollmentMapper.toAuditValues(enrollment)));
    }
}
