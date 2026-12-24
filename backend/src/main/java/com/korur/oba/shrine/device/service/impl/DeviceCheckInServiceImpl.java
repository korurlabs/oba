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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.constant.DeviceCheckInConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.constant.service.DeviceCheckInServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceCommandDelivery;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceEnrollmentMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineDeliveryService;
import com.korur.oba.shrine.device.service.DeviceCheckInService;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationStatusService;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.service.DeviceRetireService;
import com.korur.oba.shrine.device.service.DeviceWarpProfileService;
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
 * became ACTIVE and cancels the enrollment's open commands, so nothing acts on the Mac afterwards. A
 * connect records the Mac's answer on the command it reports on and hands out the next one; the
 * acknowledgement of a retirement's RemoveProfile ends the management like a CheckOut, as REMOVED.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class DeviceCheckInServiceImpl implements DeviceCheckInService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCheckInServiceImpl.class);
    // A lock or an erase must reach a stolen Mac even after it enrolls again, so these follow the new enrollment.
    private static final List<DeviceCommandRequestType> COMMANDS_KEPT_ON_REPLACE =
            List.of(DeviceCommandRequestType.DEVICE_LOCK, DeviceCommandRequestType.ERASE_DEVICE);
    // An enrollment that has not become ACTIVE yet and is voided when the Mac's management ends.
    private static final List<DeviceEnrollmentStatus> UNPROMOTED_STATUSES =
            List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED);
    // On Idle the Mac may be given a command never sent, one sent but never answered (an Idle means the Mac
    // holds no command, so the send was lost), or one it declined earlier with NotNow.
    private static final List<DeviceCommandStatus> DELIVERABLE_ON_IDLE =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT, DeviceCommandStatus.NOT_NOW);
    // Apple's client sends Idle once it can run a declined command again, so after any report the declined
    // commands wait for that Idle and the Mac is never handed back what it cannot run yet.
    private static final List<DeviceCommandStatus> DELIVERABLE_AFTER_REPORT =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT);

    private final DeviceRepository deviceRepository;
    private final DeviceEnrollmentRepository deviceEnrollmentRepository;
    private final DeviceCommandRepository deviceCommandRepository;
    private final DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    private final DeviceEnrollmentMapper deviceEnrollmentMapper;
    private final DeviceCheckInValidator deviceCheckInValidator;
    private final AppleConnectionQueryService appleConnectionQueryService;
    private final AuditService auditService;
    private final AuditLogMapper auditLogMapper;
    private final AESEncryptionService aesEncryptionService;
    private final AppleMdmPlistHelper appleMdmPlistHelper;
    private final DeviceInventoryService deviceInventoryService;
    private final DeviceDeclarationQueryService deviceDeclarationQueryService;
    private final DeviceDeclarationStatusService deviceDeclarationStatusService;
    private final DeviceProfileService deviceProfileService;
    private final DeviceRetireService deviceRetireService;
    private final DeviceFileVaultKeyService deviceFileVaultKeyService;
    private final DeviceBaselineDeliveryService deviceBaselineDeliveryService;
    private final DeviceWarpProfileService deviceWarpProfileService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void authenticate(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        // Record what was asked by ids only; the message carries the Mac's push secrets.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_RECEIVED,
                principal.enrollmentId(), message.messageType());
        // Ulak never serves a user channel, so UserAuthenticate changes nothing and answers 410.
        deviceCheckInValidator.ensureDeviceChannel(message, principal.enrollmentId());
        // The push topic must be the one of the path connection's push certificate.
        Optional<AppleDeviceConnection> connection = appleConnectionQueryService.findDeviceConnection(
                principal.connectionId());
        deviceCheckInValidator.ensureTopicOfConnection(connection, message, principal.enrollmentId());
        // Lock the device first, so no two transitions of one Mac interleave.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(principal.deviceId(),
                principal.organizationId());
        Device device = deviceCheckInValidator.ensureDeviceExists(lockedDevice, principal.enrollmentId(),
                message.messageType());
        // Re-read the signer's enrollment under the lock; the signature check saw an older state.
        Optional<DeviceEnrollment> storedEnrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        DeviceEnrollment enrollment = deviceCheckInValidator.ensureEnrollmentOfDevice(storedEnrollment, principal,
                message.messageType());
        // Only an enrollment the Mac has not presented itself for yet takes Authenticate.
        deviceCheckInValidator.ensureAuthenticateAllowed(enrollment);
        // The Mac must be the one that attested at issuance.
        deviceCheckInValidator.ensureAttestedIdentity(enrollment, message);
        Instant now = Instant.now();
        // Keep the enrollment as it was, for the audit row.
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        // The Mac has presented itself; its first TokenUpdate makes the enrollment ACTIVE.
        enrollment.setStatus(DeviceEnrollmentStatus.AUTHENTICATED);
        // What the Mac reports about itself is shown on its device page.
        updateDeviceDetails(device, message);
        device.setLastCheckInAt(now);
        // A Mac has no user, so the audit row has no actor; it is written in the check-in's transaction.
        auditService.logInCurrentTransaction(auditLogMapper.toRequest(enrollment.getOrganizationId(), null,
                DeviceCheckInConstant.AUDIT_ACTION_AUTHENTICATED, DeviceCheckInConstant.AUDIT_ENTITY_TYPE,
                enrollment.getId(), oldValues, deviceEnrollmentMapper.toAuditValues(enrollment)));
        // Record the outcome by ids and the new status only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_HANDLED,
                enrollment.getId(), message.messageType(), enrollment.getStatus());
    }

    @Override
    @Transactional
    public void updateToken(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        // Record what was asked by ids only; the message carries the Mac's push secrets.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_RECEIVED,
                principal.enrollmentId(), message.messageType());
        // A TokenUpdate naming a user belongs to a user channel, which Ulak never serves.
        deviceCheckInValidator.ensureDeviceChannel(message, principal.enrollmentId());
        // The push topic must be the one of the path connection's push certificate.
        Optional<AppleDeviceConnection> connection = appleConnectionQueryService.findDeviceConnection(
                principal.connectionId());
        deviceCheckInValidator.ensureTopicOfConnection(connection, message, principal.enrollmentId());
        // A TokenUpdate that may promote the enrollment queues the baseline, so it takes the baseline lock before
        // the device-row lock, as a baseline change does.
        lockBaselineBeforePromotion(principal);
        // Lock the device first, so no two transitions of one Mac interleave.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(principal.deviceId(),
                principal.organizationId());
        Device device = deviceCheckInValidator.ensureDeviceExists(lockedDevice, principal.enrollmentId(),
                message.messageType());
        // Re-read the signer's enrollment under the lock; the signature check saw an older state.
        Optional<DeviceEnrollment> storedEnrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        DeviceEnrollment enrollment = deviceCheckInValidator.ensureEnrollmentOfDevice(storedEnrollment, principal,
                message.messageType());
        // A first enrollment must have passed Authenticate; a renewal may skip it.
        deviceCheckInValidator.ensureTokenUpdateAllowed(enrollment);
        Instant now = Instant.now();
        // An enrollment that is not ACTIVE yet is promoted now, which ends the device's ACTIVE enrollment.
        Optional<DeviceEnrollment> enrollmentToEnd = findEnrollmentToEnd(device, enrollment);
        // A renewal must renew that ACTIVE enrollment, attested by the same Mac.
        deviceCheckInValidator.ensureRenewsActiveEnrollment(device, enrollment, enrollmentToEnd,
                message.messageType());
        // Keep the enrollment as it was, for the audit row of the promotion.
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        // A renewal keeps the Mac's escrowed bootstrap token, which no TokenUpdate carries; the push values
        // copied with it are overwritten by this TokenUpdate below.
        copyValuesOfRenewedEnrollment(enrollment, enrollmentToEnd);
        // End the older enrollment first, because the database allows one ACTIVE enrollment per device.
        endEnrollmentBeforePromotion(enrollment, enrollmentToEnd, now);
        // Its open commands follow the promoted enrollment as renewal or re-enrollment requires.
        moveCommandsToPromotedEnrollment(enrollment, enrollmentToEnd, now);
        // Only the TokenUpdate that makes the enrollment ACTIVE asks for its first inventory.
        boolean promotedNow = enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE;
        // Make the enrollment ACTIVE, unless it already is.
        activateEnrollment(device, enrollment, enrollmentToEnd, oldValues, now);
        // A Mac sends TokenUpdate again whenever its token changes and after a cleared token, so every
        // TokenUpdate overwrites the stored push values.
        enrollment.setPushTopic(message.topic());
        enrollment.setPushToken(message.pushToken());
        enrollment.setPushMagic(message.pushMagic());
        enrollment.setAwaitingConfiguration(message.awaitingConfiguration());
        device.setLastCheckInAt(now);
        // A new Mac gets every baseline profile on enrollment, queued before its first profile list is asked for.
        queueFirstBaseline(promotedNow, device, enrollment);
        // A new Mac shows its model and security state right after enrollment, not at the next daily run.
        queueFirstInventory(promotedNow, device);
        // Record the outcome by ids and the new status only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_HANDLED,
                enrollment.getId(), message.messageType(), enrollment.getStatus());
    }

    @Override
    @Transactional
    public void checkOut(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        // Record what was asked by ids only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_RECEIVED,
                principal.enrollmentId(), message.messageType());
        // A CheckOut naming a user belongs to a user channel, which Ulak never serves.
        deviceCheckInValidator.ensureDeviceChannel(message, principal.enrollmentId());
        // Lock the device first, so no two transitions of one Mac interleave.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(principal.deviceId(),
                principal.organizationId());
        Device device = deviceCheckInValidator.ensureDeviceExists(lockedDevice, principal.enrollmentId(),
                message.messageType());
        // Re-read the signer's enrollment under the lock; the signature check saw an older state.
        Optional<DeviceEnrollment> storedEnrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        DeviceEnrollment enrollment = deviceCheckInValidator.ensureEnrollmentOfDevice(storedEnrollment, principal,
                message.messageType());
        // Only an ACTIVE enrollment, or a renewal promoted by this CheckOut, has management to end.
        deviceCheckInValidator.ensureCheckOutAllowed(enrollment);
        Instant now = Instant.now();
        // A renewal not promoted yet is promoted first, so the CheckOut ends the identity the Mac uses.
        Optional<DeviceEnrollment> enrollmentToEnd = findEnrollmentToEnd(device, enrollment);
        // A renewal must renew the device's ACTIVE enrollment, attested by the same Mac.
        deviceCheckInValidator.ensureRenewsActiveEnrollment(device, enrollment, enrollmentToEnd,
                message.messageType());
        // Keep the enrollment as it was, for the audit row of the promotion.
        Map<String, Object> promotionOldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        // A renewal promoted without a TokenUpdate takes the push values of the enrollment it renews.
        copyValuesOfRenewedEnrollment(enrollment, enrollmentToEnd);
        // End the renewed enrollment first, because the database allows one ACTIVE enrollment per device.
        endEnrollmentBeforePromotion(enrollment, enrollmentToEnd, now);
        // The renewal takes over every open command of the renewed enrollment.
        moveCommandsToPromotedEnrollment(enrollment, enrollmentToEnd, now);
        // Make the renewal ACTIVE, unless the enrollment already is.
        activateEnrollment(device, enrollment, enrollmentToEnd, promotionOldValues, now);
        // The enrollment ends because the Mac removed its management profile.
        endManagement(true, device, enrollment, DeviceDeactivationReason.CHECKED_OUT,
                DeviceCheckInConstant.AUDIT_ACTION_CHECKED_OUT, now);
        // Record the outcome by ids and the new status only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_HANDLED,
                enrollment.getId(), message.messageType(), enrollment.getStatus());
    }

    @Override
    @Transactional
    public Optional<byte[]> answerDeclarativeManagement(UlakDevicePrincipal principal,
            DeviceCheckInMessage message) {
        // Record what was asked by ids only.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CHECK_IN_RECEIVED,
                principal.enrollmentId(), message.messageType());
        // Ulak never serves a user channel, so a user's declarative management answers 410.
        deviceCheckInValidator.ensureDeviceChannel(message, principal.enrollmentId());
        // Lock the device first, so no two transitions of one Mac interleave.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(principal.deviceId(),
                principal.organizationId());
        Device device = deviceCheckInValidator.ensureDeviceExists(lockedDevice, principal.enrollmentId(),
                message.messageType());
        // Re-read the signer's enrollment under the lock; the signature check saw an older state.
        Optional<DeviceEnrollment> storedEnrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        DeviceEnrollment enrollment = deviceCheckInValidator.ensureEnrollmentOfDevice(storedEnrollment, principal,
                message.messageType());
        // Only a managed Mac, with an ACTIVE enrollment or a renewal promoted now, takes declarative management.
        deviceCheckInValidator.ensureDeclarativeManagementAllowed(enrollment);
        Instant now = Instant.now();
        // A renewal not promoted yet is promoted first, so the Mac syncs under the identity it uses.
        Optional<DeviceEnrollment> enrollmentToEnd = findEnrollmentToEnd(device, enrollment);
        // A renewal must renew the device's ACTIVE enrollment, attested by the same Mac.
        deviceCheckInValidator.ensureRenewsActiveEnrollment(device, enrollment, enrollmentToEnd,
                message.messageType());
        // Keep the enrollment as it was, for the audit row of the promotion.
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        // A renewal promoted without a TokenUpdate takes the push values of the enrollment it renews.
        copyValuesOfRenewedEnrollment(enrollment, enrollmentToEnd);
        // End the renewed enrollment first, because the database allows one ACTIVE enrollment per device.
        endEnrollmentBeforePromotion(enrollment, enrollmentToEnd, now);
        // The renewal takes over every open command of the renewed enrollment.
        moveCommandsToPromotedEnrollment(enrollment, enrollmentToEnd, now);
        // Make the renewal ACTIVE, unless the enrollment already is.
        activateEnrollment(device, enrollment, enrollmentToEnd, oldValues, now);
        // Answer the endpoint the Mac asked for, or store its status report.
        Optional<byte[]> answer = answerEndpoint(principal, message);
        device.setLastCheckInAt(now);
        // Record the outcome by ids only; every Mac syncs often, so this read stays out of the info log.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceCheckInServiceLogConstant.DECLARATIVE_MANAGEMENT_ANSWERED, enrollment.getId(),
                message.endpoint());
        return answer;
    }

    @Override
    @Transactional
    public Optional<byte[]> connect(UlakDevicePrincipal principal, DeviceConnectMessage message) {
        // Record what was asked by ids only; a command result can carry secrets of the Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CONNECT_RECEIVED,
                principal.enrollmentId(), message.status(), message.commandUuid());
        // A ProfileList answer may store the baseline profiles, so while one was never stored it takes the
        // baseline lock before the device-row lock.
        lockBaselineBeforeProfileList(principal, message);
        // Lock the device first, so no two transitions of one Mac interleave.
        Optional<Device> lockedDevice = deviceRepository.findByIdAndOrganizationIdForUpdate(principal.deviceId(),
                principal.organizationId());
        Device device = deviceCheckInValidator.ensureDeviceExists(lockedDevice, principal.enrollmentId(),
                message.status());
        // Re-read the signer's enrollment under the lock; the signature check saw an older state.
        Optional<DeviceEnrollment> storedEnrollment = deviceEnrollmentRepository.findByIdAndOrganizationId(
                principal.enrollmentId(), principal.organizationId());
        DeviceEnrollment enrollment = deviceCheckInValidator.ensureEnrollmentOfDevice(storedEnrollment, principal,
                message.status());
        // Only an ACTIVE enrollment, or a renewal promoted by this connect, has commands.
        deviceCheckInValidator.ensureConnectAllowed(enrollment, message.status());
        Instant now = Instant.now();
        // A renewal not promoted yet is promoted first, so the Mac reports under the identity it uses.
        Optional<DeviceEnrollment> enrollmentToEnd = findEnrollmentToEnd(device, enrollment);
        // A renewal must renew the device's ACTIVE enrollment, attested by the same Mac.
        deviceCheckInValidator.ensureRenewsActiveEnrollment(device, enrollment, enrollmentToEnd, message.status());
        // Keep the enrollment as it was, for the audit row of the promotion.
        Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
        // A renewal promoted without a TokenUpdate takes the push values of the enrollment it renews.
        copyValuesOfRenewedEnrollment(enrollment, enrollmentToEnd);
        // End the renewed enrollment first, because the database allows one ACTIVE enrollment per device.
        endEnrollmentBeforePromotion(enrollment, enrollmentToEnd, now);
        // The renewal takes over every open command, so a report on one of them is not lost.
        moveCommandsToPromotedEnrollment(enrollment, enrollmentToEnd, now);
        // Make the renewal ACTIVE, unless the enrollment already is.
        activateEnrollment(device, enrollment, enrollmentToEnd, oldValues, now);
        // Find the command the status reports on, among the enrollment's own commands only.
        Optional<DeviceCommand> reportedCommand = findReportedCommand(enrollment, message);
        // A report on a command the Mac was not given, or already answered, changes nothing.
        deviceCheckInValidator.ensureCommandAwaitingReport(reportedCommand, message, enrollment.getId());
        // Record the Mac's answer on the command.
        recordCommandStatus(reportedCommand, message, now);
        // An inventory answer is stored with the acknowledgement that carried it, or not at all; a profile list
        // that lacks a baseline profile also queues its install.
        recordInventoryAnswer(reportedCommand, message, device, enrollment);
        // A profile command's answer also decides where that profile stands on the Mac.
        recordProfileAnswer(reportedCommand, message);
        // The Mac that acknowledges the removal its retirement asked for has left management, as on a CheckOut.
        boolean retirementAcknowledged = isRetirementAcknowledged(reportedCommand, message);
        endManagement(retirementAcknowledged, device, enrollment, DeviceDeactivationReason.REMOVED,
                DeviceCheckInConstant.AUDIT_ACTION_REMOVED, now);
        // A rotated FileVault key becomes the device's current key with the acknowledgement that carried it.
        recordRotatedRecoveryKey(reportedCommand, message, device);
        // Which commands the Mac may be handed depends on what it reported.
        List<DeviceCommandStatus> deliverableStatuses = selectDeliverableStatuses(message);
        // Hand out the oldest command the Mac may run next, now SENT, as the body the Mac receives.
        Optional<byte[]> delivery = deliverCommand(enrollment, deliverableStatuses, now);
        device.setLastCheckInAt(now);
        // Record the outcome by ids and statuses only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.CONNECT_HANDLED,
                enrollment.getId(), message.status(), message.commandUuid(), delivery.isPresent());
        return delivery;
    }

    /** The device's ACTIVE enrollment that promoting this enrollment ends; none when it is ACTIVE already. */
    private Optional<DeviceEnrollment> findEnrollmentToEnd(Device device, DeviceEnrollment enrollment) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "findEnrollmentToEnd", enrollment.getId());
        Optional<DeviceEnrollment> enrollmentToEnd = Optional.empty();
        // Only an enrollment that is not ACTIVE yet is promoted and ends the one before it.
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE) {
            enrollmentToEnd = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(device.getId(),
                    device.getOrganizationId(), DeviceEnrollmentStatus.ACTIVE);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "findEnrollmentToEnd", enrollment.getId());
        return enrollmentToEnd;
    }

    /**
     * Gives a promoted renewal the push values and the bootstrap token of the enrollment it renews, so the
     * Mac stays reachable before its next TokenUpdate and keeps the token it escrowed once.
     */
    private void copyValuesOfRenewedEnrollment(DeviceEnrollment enrollment,
            Optional<DeviceEnrollment> enrollmentToEnd) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "copyValuesOfRenewedEnrollment", enrollment.getId());
        // Only a renewal that ends an ACTIVE enrollment takes over its push values.
        if (enrollmentToEnd.isPresent() && enrollment.getRenewsEnrollmentId() != null) {
            DeviceEnrollment renewed = enrollmentToEnd.get();
            enrollment.setPushTopic(renewed.getPushTopic());
            enrollment.setPushToken(renewed.getPushToken());
            enrollment.setPushMagic(renewed.getPushMagic());
            enrollment.setBootstrapTokenEncrypted(renewed.getBootstrapTokenEncrypted());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "copyValuesOfRenewedEnrollment", enrollment.getId());
    }

    /**
     * Sets the older ACTIVE enrollment INACTIVE and flushes it before the promoted one becomes ACTIVE: a
     * renewal ends it as RENEWED, enrolling again as REPLACED.
     */
    private void endEnrollmentBeforePromotion(DeviceEnrollment enrollment, Optional<DeviceEnrollment> enrollmentToEnd,
            Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "endEnrollmentBeforePromotion", enrollment.getId());
        // A first enrollment of the Mac has no older enrollment to end.
        if (enrollmentToEnd.isPresent()) {
            DeviceEnrollment ended = enrollmentToEnd.get();
            DeviceDeactivationReason reason = DeviceDeactivationReason.REPLACED;
            // A renewal keeps the Mac's management; enrolling again replaces it.
            if (enrollment.getRenewsEnrollmentId() != null) {
                reason = DeviceDeactivationReason.RENEWED;
            }
            Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(ended);
            ended.setStatus(DeviceEnrollmentStatus.INACTIVE);
            ended.setDeactivationReason(reason);
            ended.setDeactivatedAt(now);
            deviceEnrollmentRepository.saveAndFlush(ended);
            // The audit trail shows when and why the older identity of the Mac stopped working.
            auditService.logInCurrentTransaction(auditLogMapper.toRequest(ended.getOrganizationId(), null,
                    DeviceCheckInConstant.AUDIT_ACTION_ENDED, DeviceCheckInConstant.AUDIT_ENTITY_TYPE, ended.getId(),
                    oldValues, deviceEnrollmentMapper.toAuditValues(ended)));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "endEnrollmentBeforePromotion", enrollment.getId());
    }

    /**
     * Moves the ended enrollment's commands to the promoted one: a renewal takes every open command, and
     * enrolling again only an open lock or erase while the other open commands are cancelled.
     */
    private void moveCommandsToPromotedEnrollment(DeviceEnrollment enrollment,
            Optional<DeviceEnrollment> enrollmentToEnd, Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "moveCommandsToPromotedEnrollment", enrollment.getId());
        // Without an ended enrollment there is no command to move.
        if (enrollmentToEnd.isPresent() && enrollment.getRenewsEnrollmentId() != null) {
            deviceCommandRepository.moveRenewedCommands(enrollmentToEnd.get().getId(), enrollment.getId(),
                    DeviceConstant.OPEN_COMMAND_STATUSES, DeviceCommandStatus.EXPIRED, now);
        } else if (enrollmentToEnd.isPresent()) {
            deviceCommandRepository.moveOpenCommands(enrollmentToEnd.get().getId(), enrollment.getId(),
                    DeviceConstant.OPEN_COMMAND_STATUSES, COMMANDS_KEPT_ON_REPLACE, now);
            deviceCommandRepository.cancelOpenCommands(enrollmentToEnd.get().getId(), DeviceConstant.OPEN_COMMAND_STATUSES,
                    DeviceCommandStatus.CANCELED, now);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "moveCommandsToPromotedEnrollment", enrollment.getId());
    }

    /** Makes a promoted enrollment the Mac's ACTIVE one and audits it; an ACTIVE enrollment stays as it is. */
    private void activateEnrollment(Device device, DeviceEnrollment enrollment,
            Optional<DeviceEnrollment> enrollmentToEnd, Map<String, Object> oldValues, Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "activateEnrollment", enrollment.getId());
        // Only an enrollment that is not ACTIVE yet is promoted.
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE) {
            enrollment.setStatus(DeviceEnrollmentStatus.ACTIVE);
            enrollment.setEnrolledAt(now);
            // The device follows its newest ACTIVE enrollment.
            device.setStatus(DeviceStatus.ENROLLED);
            auditService.logInCurrentTransaction(auditLogMapper.toRequest(enrollment.getOrganizationId(), null,
                    DeviceCheckInConstant.AUDIT_ACTION_ACTIVATED, DeviceCheckInConstant.AUDIT_ENTITY_TYPE,
                    enrollment.getId(), oldValues, deviceEnrollmentMapper.toAuditValues(enrollment)));
            UUID previousId = null;
            DeviceDeactivationReason reason = DeviceDeactivationReason.REPLACED;
            // Name the ended enrollment and why it ended, when there was one.
            if (enrollmentToEnd.isPresent()) {
                previousId = enrollmentToEnd.get().getId();
                reason = enrollmentToEnd.get().getDeactivationReason();
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.ENROLLMENT_PROMOTED,
                    enrollment.getId(), previousId, reason);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "activateEnrollment", enrollment.getId());
    }

    /** The command of the enrollment that the status reports on; none for Idle or a CommandUUID Ulak never made. */
    private Optional<DeviceCommand> findReportedCommand(DeviceEnrollment enrollment, DeviceConnectMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "findReportedCommand", enrollment.getId());
        Optional<DeviceCommand> reportedCommand = Optional.empty();
        // Idle reports on no command; every other status names one by its CommandUUID.
        if (message.status() != DeviceConnectStatus.IDLE && message.commandUuid() != null) {
            reportedCommand = deviceCommandRepository.findByCommandUuidAndEnrollmentIdAndOrganizationId(
                    message.commandUuid(), enrollment.getId(), enrollment.getOrganizationId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "findReportedCommand", enrollment.getId());
        return reportedCommand;
    }

    /**
     * Records the Mac's answer: Acknowledged keeps the result encrypted, Error and CommandFormatError keep
     * the ErrorChain, and NotNow keeps the command open until the Mac connects again.
     */
    private void recordCommandStatus(Optional<DeviceCommand> reportedCommand, DeviceConnectMessage message,
            Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "recordCommandStatus", message.commandUuid());
        // Idle reports on no command, so it never comes with one and has nothing to record.
        if (reportedCommand.isPresent()) {
            DeviceCommand command = reportedCommand.get();
            switch (message.status()) {
                // The result can hold secrets of the Mac, so it is stored only encrypted.
                case ACKNOWLEDGED -> {
                    command.setStatus(DeviceCommandStatus.ACKNOWLEDGED);
                    command.setResultPlistEncrypted(aesEncryptionService.encrypt(message.resultPlist()));
                    command.setCompletedAt(now);
                }
                case ERROR -> {
                    command.setStatus(DeviceCommandStatus.ERROR);
                    command.setErrorChain(message.errorChain());
                    command.setCompletedAt(now);
                }
                case COMMAND_FORMAT_ERROR -> {
                    command.setStatus(DeviceCommandStatus.COMMAND_FORMAT_ERROR);
                    command.setErrorChain(message.errorChain());
                    command.setCompletedAt(now);
                }
                // A command given up after it was sent stays given up when the Mac declines it.
                case NOT_NOW -> {
                    if (command.getStatus() == DeviceCommandStatus.SENT) {
                        command.setStatus(DeviceCommandStatus.NOT_NOW);
                    }
                }
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.COMMAND_STATUS_RECORDED,
                    command.getCommandUuid(), command.getRequestType(), command.getStatus());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "recordCommandStatus", message.commandUuid());
    }

    /**
     * Takes the baseline lock when the signer's enrollment is not ACTIVE yet, so a baseline change running
     * meanwhile either finishes first or lists the promoted Mac. Decided before the device-row lock by a query
     * that loads no enrollment: the read under that lock must be the first load of this transaction, or it
     * would return a stale instance and miss a CheckOut that voided the enrollment or a parallel TokenUpdate
     * that promoted it meanwhile. An enrollment never returns to PENDING or AUTHENTICATED, so one that is not
     * found unpromoted here is never promoted by this TokenUpdate, and one ended or promoted meanwhile only
     * costs a lock this TokenUpdate does not need.
     */
    private void lockBaselineBeforePromotion(UlakDevicePrincipal principal) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "lockBaselineBeforePromotion", principal.enrollmentId());
        boolean unpromoted = deviceEnrollmentRepository.existsByIdAndOrganizationIdAndStatusIn(
                principal.enrollmentId(), principal.organizationId(), UNPROMOTED_STATUSES);
        // Only an enrollment this TokenUpdate may still promote gets the baseline queued, so only then the lock.
        if (unpromoted) {
            deviceBaselineDeliveryService.lockBaseline(principal.organizationId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "lockBaselineBeforePromotion", principal.enrollmentId());
    }

    /**
     * Takes the baseline lock, while a baseline profile was never stored, for an acknowledged ProfileList answer;
     * any other report stores no profile and takes no lock. Decided by a query that loads no command, so the
     * read of the reported command under the device-row lock is current.
     */
    private void lockBaselineBeforeProfileList(UlakDevicePrincipal principal, DeviceConnectMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "lockBaselineBeforeProfileList", principal.enrollmentId());
        // Only an acknowledged report on a command carries a profile list; Idle, Error and NotNow carry none.
        if (message.status() != DeviceConnectStatus.ACKNOWLEDGED || message.commandUuid() == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                    "lockBaselineBeforeProfileList", principal.enrollmentId());
            return;
        }
        boolean profileListAnswer = deviceCommandRepository.existsByCommandUuidAndOrganizationIdAndRequestType(
                message.commandUuid(), principal.organizationId(), DeviceCommandRequestType.PROFILE_LIST);
        // Only a ProfileList answer may store the baseline profiles, so only it may need the lock.
        if (profileListAnswer) {
            deviceBaselineDeliveryService.lockBaselineWhileProfilesMissing(principal.organizationId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "lockBaselineBeforeProfileList", principal.enrollmentId());
    }

    /** Queues every baseline profile and a declaration sync for an enrollment this TokenUpdate made ACTIVE. */
    private void queueFirstBaseline(boolean promotedNow, Device device, DeviceEnrollment enrollment) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "queueFirstBaseline", enrollment.getId());
        // Only a newly ACTIVE Mac lacks the baseline; a Mac already ACTIVE got it when it was promoted.
        if (promotedNow) {
            deviceBaselineDeliveryService.deliverToNewMac(device.getOrganizationId(), device.getId(),
                    enrollment.getId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "queueFirstBaseline", enrollment.getId());
    }

    /** Queues the inventory commands for an enrollment this TokenUpdate made ACTIVE. */
    private void queueFirstInventory(boolean promotedNow, Device device) {
        if (promotedNow) {
            deviceInventoryService.queueInventory(device.getOrganizationId(), device.getId());
        }
    }

    /**
     * Stores the answer of an acknowledged DeviceInformation, SecurityInfo, InstalledApplicationList or
     * ProfileList command as the device's inventory; any other report has no inventory to store. A profile list
     * that lacks a baseline profile queues its install, so a Mac enrolled before the profiles were delivered on
     * enrollment, or one that lost a profile, gets it back. The same answer queues the Cloudflare WARP profile
     * when the Mac lacks it or runs an older version, and its removal once the organization has no connection.
     */
    private void recordInventoryAnswer(Optional<DeviceCommand> reportedCommand, DeviceConnectMessage message,
            Device device, DeviceEnrollment enrollment) {
        if (reportedCommand.isEmpty() || message.status() != DeviceConnectStatus.ACKNOWLEDGED) {
            return;
        }
        DeviceCommandRequestType requestType = reportedCommand.get().getRequestType();
        if (requestType == DeviceCommandRequestType.DEVICE_INFORMATION) {
            DeviceInformationReport report = appleMdmPlistHelper.readDeviceInformation(message.resultPlist());
            deviceInventoryService.recordDeviceInformation(device.getOrganizationId(), device.getId(), report);
        } else if (requestType == DeviceCommandRequestType.SECURITY_INFO) {
            DeviceSecurityReport report = appleMdmPlistHelper.readSecurityInfo(message.resultPlist());
            deviceInventoryService.recordSecurityInfo(device.getOrganizationId(), device.getId(), report);
        } else if (requestType == DeviceCommandRequestType.INSTALLED_APPLICATION_LIST) {
            List<DeviceInstalledAppReport> apps = appleMdmPlistHelper.readInstalledApplications(message.resultPlist());
            deviceInventoryService.recordInstalledApplications(device.getOrganizationId(), device.getId(), apps);
        } else if (requestType == DeviceCommandRequestType.PROFILE_LIST) {
            // The installed profiles are kept by identifier, for the comparison with the organization's profiles.
            List<String> profileIdentifiers = appleMdmPlistHelper.readProfileList(message.resultPlist());
            deviceInventoryService.recordProfileList(device.getOrganizationId(), device.getId(), profileIdentifiers);
            deviceBaselineDeliveryService.deliverMissingProfiles(device.getOrganizationId(), device.getId(),
                    enrollment.getId(), profileIdentifiers);
            deviceWarpProfileService.deliverWarpProfile(device.getOrganizationId(), device.getId(),
                    enrollment.getId(), profileIdentifiers);
        }
    }

    /** Hands a reported command to the profile domain, which keeps only the answers to profile commands. */
    private void recordProfileAnswer(Optional<DeviceCommand> reportedCommand, DeviceConnectMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "recordProfileAnswer", message.commandUuid());
        // A report that names no known command has no answer to record.
        if (reportedCommand.isPresent()) {
            deviceProfileService.recordCommandResult(reportedCommand.get());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "recordProfileAnswer", message.commandUuid());
    }

    /**
     * Purpose:
     * Escrows the new recovery key of an acknowledged RotateFileVaultKey through the same path as a key the
     * Mac reports, so it supersedes the key that was revealed. The command always names the escrow
     * certificate, so an acknowledgement without a new key means Ulak cannot reveal the Mac's key until the
     * Mac reports it again; that is logged as a warning, with ids only.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param reportedCommand the command the message reports on, if Ulak knows it
     * @param message         the connect message of the Mac
     * @param device          the Mac that answered
     */
    private void recordRotatedRecoveryKey(Optional<DeviceCommand> reportedCommand, DeviceConnectMessage message,
            Device device) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.ROTATED_KEY_RECORDING,
                message.commandUuid());
        // Only an acknowledged rotation carries a new key; every other report leaves the escrow as it is.
        boolean rotationAcknowledged = reportedCommand.isPresent()
                && message.status() == DeviceConnectStatus.ACKNOWLEDGED
                && reportedCommand.get().getRequestType() == DeviceCommandRequestType.ROTATE_FILEVAULT_KEY;
        boolean rotatedKeyEscrowed = false;
        if (rotationAcknowledged) {
            Optional<String> rotatedRecoveryKey = appleMdmPlistHelper.readRotatedRecoveryKey(message.resultPlist());
            // The new key arrives encrypted to the escrow certificate and is stored as received.
            if (rotatedRecoveryKey.isPresent()) {
                deviceFileVaultKeyService.escrow(device.getOrganizationId(), device.getId(), rotatedRecoveryKey.get());
                rotatedKeyEscrowed = true;
            } else {
                // The Mac changed its key without returning it, so the escrow keeps the key it replaced.
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.ROTATED_KEY_MISSING,
                        message.commandUuid(), device.getId());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.ROTATED_KEY_RECORDED,
                message.commandUuid(), rotatedKeyEscrowed);
    }

    /** The statuses of the commands the Mac may be handed now; declined ones only on Idle. */
    private List<DeviceCommandStatus> selectDeliverableStatuses(DeviceConnectMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "selectDeliverableStatuses", message.commandUuid());
        List<DeviceCommandStatus> deliverableStatuses = DELIVERABLE_AFTER_REPORT;
        // A declined command offered before the Mac's next Idle would only be declined again.
        if (message.status() == DeviceConnectStatus.IDLE) {
            deliverableStatuses = DELIVERABLE_ON_IDLE;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "selectDeliverableStatuses", message.commandUuid());
        return deliverableStatuses;
    }

    /**
     * Marks the oldest deliverable command SENT and returns the body the Mac receives; nothing when there is
     * none. A command whose stored payload or PIN cannot be decrypted, or whose payload cannot be read, is
     * ended as COMMAND_FORMAT_ERROR without an ErrorChain, which tells it apart from one the Mac refused to
     * read, and the next one is taken, so one broken command never blocks the commands behind it. Such a
     * command is also handed to the profile domain, since no answer from the Mac will ever end the profile
     * row it decides. A lock or an erase is destructive, so it is delivered only when every stored secret of
     * it was decrypted.
     */
    private Optional<byte[]> deliverCommand(DeviceEnrollment enrollment, List<DeviceCommandStatus> deliverableStatuses,
            Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "deliverCommand", enrollment.getId());
        Optional<byte[]> delivery = Optional.empty();
        Optional<DeviceCommand> nextCommand =
                deviceCommandRepository.findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                        enrollment.getId(), enrollment.getOrganizationId(), deliverableStatuses);
        // Each ended command leaves the deliverable statuses, so the loop ends when the queue runs out.
        while (delivery.isEmpty() && nextCommand.isPresent()) {
            DeviceCommand command = nextCommand.get();
            String commandPlist = null;
            String commandPin = null;
            try {
                // A lock or erase keeps its PIN apart from the payload; it joins the command only now. It is
                // decrypted first, so a PIN that fails leaves no payload and the command is never sent without it.
                if (command.getLockPinEncrypted() != null) {
                    commandPin = aesEncryptionService.decrypt(command.getLockPinEncrypted());
                }
                commandPlist = aesEncryptionService.decrypt(command.getPayloadPlistEncrypted());
            } catch (RuntimeException e) {
                // The command is ended below; the failure names the command only, never its payload or PIN.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceCheckInServiceLogConstant.COMMAND_PAYLOAD_UNDECRYPTABLE, e, command.getCommandUuid());
            }
            // An empty payload, or a command with any stored secret that did not decrypt, has nothing to write.
            if (commandPlist != null && !commandPlist.isBlank()) {
                delivery = appleMdmPlistHelper.writeCommand(new DeviceCommandDelivery(command.getCommandUuid(),
                        command.getRequestType(), commandPlist, commandPin));
            }
            if (delivery.isPresent()) {
                // The Mac's answer is accepted only for a command marked SENT to it.
                command.setStatus(DeviceCommandStatus.SENT);
                command.setSentAt(now);
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.COMMAND_SENT,
                        command.getCommandUuid(), command.getRequestType());
            } else {
                // The command is ended here, as the Mac will never answer one it was not given.
                command.setStatus(DeviceCommandStatus.COMMAND_FORMAT_ERROR);
                command.setCompletedAt(now);
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                        DeviceCheckInServiceLogConstant.COMMAND_PAYLOAD_UNREADABLE, command.getCommandUuid(),
                        command.getRequestType(), command.getEnrollmentId());
                // No answer follows, so a profile command's row learns of the failure now or never.
                deviceProfileService.recordCommandResult(command);
                // The query flushes the ended command first, so it no longer counts as deliverable.
                nextCommand = deviceCommandRepository
                        .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                                enrollment.getId(), enrollment.getOrganizationId(), deliverableStatuses);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "deliverCommand", enrollment.getId());
        return delivery;
    }

    /**
     * Whether the reported command is the retirement's RemoveProfile, the only one with a deadline, and the
     * Mac acknowledged it; an error or a NotNow leaves the Mac managed.
     */
    private boolean isRetirementAcknowledged(Optional<DeviceCommand> reportedCommand, DeviceConnectMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "isRetirementAcknowledged", message.commandUuid());
        boolean retirementAcknowledged = false;
        // Idle names no command, so it acknowledges nothing.
        if (reportedCommand.isPresent()) {
            DeviceCommand command = reportedCommand.get();
            retirementAcknowledged = command.getRequestType() == DeviceCommandRequestType.REMOVE_PROFILE
                    && command.getDeadlineAt() != null
                    && command.getStatus() == DeviceCommandStatus.ACKNOWLEDGED;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "isRetirementAcknowledged", message.commandUuid());
        return retirementAcknowledged;
    }

    /**
     * Ends the Mac's management under the enrollment when it has ended: the enrollment becomes INACTIVE for
     * the reason, every enrollment that never became ACTIVE is voided, the Mac's open enrollment requests
     * expire, the enrollment's open commands are canceled, the device is marked UNENROLLED and a Mac an
     * OWNER retired leaves the device list. A Mac has no user, so the audit rows have no actor.
     */
    private void endManagement(boolean managementEnded, Device device, DeviceEnrollment enrollment,
            DeviceDeactivationReason reason, String auditAction, Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "endManagement", enrollment.getId());
        // A Mac whose management goes on keeps its enrollment, commands and row.
        if (managementEnded) {
            Map<String, Object> oldValues = deviceEnrollmentMapper.toAuditValues(enrollment);
            enrollment.setStatus(DeviceEnrollmentStatus.INACTIVE);
            enrollment.setDeactivationReason(reason);
            enrollment.setDeactivatedAt(now);
            // Nothing may promote after management ended, so every unpromoted enrollment is voided.
            List<DeviceEnrollment> unpromoted = deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(
                    device.getId(), device.getOrganizationId(), UNPROMOTED_STATUSES);
            // Void each unpromoted enrollment of the Mac, each with its own audit row.
            for (DeviceEnrollment voided : unpromoted) {
                Map<String, Object> voidedOldValues = deviceEnrollmentMapper.toAuditValues(voided);
                voided.setStatus(DeviceEnrollmentStatus.INACTIVE);
                voided.setDeactivationReason(DeviceDeactivationReason.VOIDED);
                voided.setDeactivatedAt(now);
                // The audit trail shows that the identity was ended with the management, never used.
                auditService.logInCurrentTransaction(auditLogMapper.toRequest(voided.getOrganizationId(), null,
                        DeviceCheckInConstant.AUDIT_ACTION_VOIDED, DeviceCheckInConstant.AUDIT_ENTITY_TYPE,
                        voided.getId(), voidedOldValues, deviceEnrollmentMapper.toAuditValues(voided)));
            }
            // An open enrollment request of the Mac could start a new enrollment, so it ends too.
            deviceEnrollmentRequestRepository.expireOpenRequests(device.getOrganizationId(),
                    device.getSerialNumber(), now);
            // Commands of the ended enrollment can never be answered.
            int canceled = deviceCommandRepository.cancelOpenCommands(enrollment.getId(),
                    DeviceConstant.OPEN_COMMAND_STATUSES, DeviceCommandStatus.CANCELED, now);
            // The device keeps its row and history, no longer managed.
            device.setStatus(DeviceStatus.UNENROLLED);
            device.setLastCheckInAt(now);
            // A Mac an OWNER retired leaves the device list now that it left management.
            deviceRetireService.finishRetirement(device, enrollment.getId());
            // The audit row is written in the check-in's transaction.
            auditService.logInCurrentTransaction(auditLogMapper.toRequest(enrollment.getOrganizationId(), null,
                    auditAction, DeviceCheckInConstant.AUDIT_ENTITY_TYPE, enrollment.getId(), oldValues,
                    deviceEnrollmentMapper.toAuditValues(enrollment)));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.MANAGEMENT_ENDED,
                    enrollment.getId(), reason, unpromoted.size(), canceled);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "endManagement", enrollment.getId());
    }

    /** Records the model, macOS version and name an Authenticate reports, where the Mac sent them. */
    private void updateDeviceDetails(Device device, DeviceCheckInMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "updateDeviceDetails", device.getId());
        // A value the Mac left out keeps the stored one.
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
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "updateDeviceDetails", device.getId());
    }

    // The organization and device come from the verified signer, so a Mac only ever reads its own
    // organization's declarations and files a report under itself. A status report has no answer body.
    private Optional<byte[]> answerEndpoint(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_STARTING,
                "answerEndpoint", principal.enrollmentId());
        Optional<byte[]> answer;
        if (DeviceDeclarationConstant.ENDPOINT_STATUS.equals(message.endpoint())) {
            // Store what the Mac reports about its declarations.
            deviceDeclarationStatusService.saveStatusReport(principal.organizationId(), principal.deviceId(),
                    message.statusReport());
            answer = Optional.empty();
        } else if (message.endpoint().startsWith(DeviceDeclarationConstant.ENDPOINT_DECLARATION_PREFIX)) {
            // Serve the one declaration the Mac asks for.
            answer = Optional.of(deviceDeclarationQueryService.buildDeclarationAnswer(principal.organizationId(),
                    message.endpoint()));
        } else {
            // Answer the tokens or the declaration-items lists.
            answer = Optional.of(deviceDeclarationQueryService.buildDeclarativeManagementAnswer(
                    principal.organizationId(), message.endpoint()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, DeviceCheckInServiceLogConstant.STEP_FINISHED,
                "answerEndpoint", principal.enrollmentId());
        return answer;
    }
}
