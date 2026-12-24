package com.korur.oba.shrine.device.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.validator.DeviceCheckInValidatorLogConstant;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceMessageKind;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Purpose:
 * The refusals of a Mac's check-in message.
 *
 * Bigger picture:
 * A message that breaks a rule of the enrollment state machine answers 401 with no state change and
 * the same body whatever the rule, so a caller learns nothing about the enrollment it names; the rule
 * goes to the log only. A message of a user channel answers 410, which tells the Mac to stop asking.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class DeviceCheckInValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCheckInValidator.class);

    private final LoggingService loggingService;

    /**
     * Purpose:
     * Refuses with 410 a message of a user channel.
     *
     * Bigger picture:
     * Ulak manages the Mac and never its users, so UserAuthenticate and a message naming a user are
     * refused before anything is read or written.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param message      the message
     * @param enrollmentId the enrollment that signed the message
     * @throws GoneException DEV_STA_003 when the message belongs to a user channel
     */
    public void ensureDeviceChannel(DeviceCheckInMessage message, UUID enrollmentId) {
        if (message.messageType() == DeviceCheckInMessageType.USER_AUTHENTICATE || message.userChannel()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    DeviceCheckInValidatorLogConstant.USER_CHANNEL_REFUSED, enrollmentId, message.messageType());
            throw new GoneException(ExceptionDomainDeviceError.STA_DEVICE_USER_CHANNEL_UNSUPPORTED);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 a message whose push topic is not the topic of the path connection's push
     * certificate.
     *
     * Bigger picture:
     * A Mac enrolled under the connection listens on that topic; another topic means a profile of
     * another push certificate, which Ulak could never reach.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param connection   the path connection, empty when it is gone
     * @param message      the message
     * @param enrollmentId the enrollment that signed the message
     * @throws UnauthorizedException when the topics differ
     */
    public void ensureTopicOfConnection(Optional<AppleDeviceConnection> connection, DeviceCheckInMessage message,
            UUID enrollmentId) {
        if (connection.isEmpty() || connection.get().apnsTopic() == null
                || !connection.get().apnsTopic().equals(message.topic())) {
            throw refuse(enrollmentId, message.messageType(), DeviceCheckInValidatorLogConstant.RULE_TOPIC);
        }
    }

    /**
     * Purpose:
     * Returns the signer's device, or refuses with 401 when it is missing or deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param device       the device read under its row lock
     * @param enrollmentId the enrollment that signed the message
     * @param messageType  the kind of message
     * @return the device
     * @throws UnauthorizedException when the device is gone
     */
    public Device ensureDeviceExists(Optional<Device> device, UUID enrollmentId, DeviceMessageKind messageType) {
        return device.orElseThrow(() -> refuse(enrollmentId, messageType,
                DeviceCheckInValidatorLogConstant.RULE_DEVICE_MISSING));
    }

    /**
     * Purpose:
     * Returns the signer's enrollment, or refuses with 401 when it is gone, of another device or INACTIVE.
     *
     * Bigger picture:
     * An INACTIVE enrollment never changes state again, so its certificate is refused even if it signed
     * validly.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment  the enrollment read under the device lock
     * @param principal   the verified signer
     * @param messageType the kind of message
     * @return the enrollment
     * @throws UnauthorizedException when the enrollment may not take a message
     */
    public DeviceEnrollment ensureEnrollmentOfDevice(Optional<DeviceEnrollment> enrollment,
            UlakDevicePrincipal principal, DeviceMessageKind messageType) {
        if (enrollment.isEmpty() || !enrollment.get().getDeviceId().equals(principal.deviceId())
                || enrollment.get().getStatus() == DeviceEnrollmentStatus.INACTIVE) {
            throw refuse(principal.enrollmentId(), messageType,
                    DeviceCheckInValidatorLogConstant.RULE_ENROLLMENT_MISSING);
        }
        return enrollment.get();
    }

    /**
     * Purpose:
     * Refuses with 401 an Authenticate on an enrollment that is not PENDING.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the signer's enrollment
     * @throws UnauthorizedException when the Mac already presented itself for this enrollment
     */
    public void ensureAuthenticateAllowed(DeviceEnrollment enrollment) {
        if (enrollment.getStatus() != DeviceEnrollmentStatus.PENDING) {
            throw refuse(enrollment.getId(), DeviceCheckInMessageType.AUTHENTICATE,
                    DeviceCheckInValidatorLogConstant.RULE_STATUS);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 an Authenticate whose serial number or UDID differs from what the Mac attested at
     * issuance.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the signer's enrollment
     * @param message    the Authenticate message
     * @throws UnauthorizedException when the Mac is not the attested one
     */
    public void ensureAttestedIdentity(DeviceEnrollment enrollment, DeviceCheckInMessage message) {
        if (!enrollment.getAttestedSerialNumber().equals(message.serialNumber())
                || !enrollment.getAttestedUdid().equals(message.udid())) {
            throw refuse(enrollment.getId(), message.messageType(), DeviceCheckInValidatorLogConstant.RULE_IDENTITY);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 a TokenUpdate on a first enrollment that has not passed Authenticate.
     *
     * Bigger picture:
     * An ACTIVE enrollment takes every TokenUpdate, a first enrollment promotes from AUTHENTICATED, and a
     * renewal may promote from PENDING because the Mac renews its identity without Authenticate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the signer's enrollment
     * @throws UnauthorizedException when the enrollment's state does not allow a TokenUpdate
     */
    public void ensureTokenUpdateAllowed(DeviceEnrollment enrollment) {
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE
                && enrollment.getStatus() != DeviceEnrollmentStatus.AUTHENTICATED
                && enrollment.getRenewsEnrollmentId() == null) {
            throw refuse(enrollment.getId(), DeviceCheckInMessageType.TOKEN_UPDATE,
                    DeviceCheckInValidatorLogConstant.RULE_STATUS);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 a connect on an enrollment that is neither ACTIVE nor a renewal.
     *
     * Bigger picture:
     * Commands belong to an ACTIVE enrollment. A renewal reaches ACTIVE on its first connect, because
     * macOS may switch to the new certificate without sending Authenticate; a first enrollment that never
     * sent its TokenUpdate has no commands to fetch.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the signer's enrollment
     * @param status     the reported status, for the log line
     * @throws UnauthorizedException when the enrollment's state does not allow a connect
     */
    public void ensureConnectAllowed(DeviceEnrollment enrollment, DeviceConnectStatus status) {
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE && enrollment.getRenewsEnrollmentId() == null) {
            throw refuse(enrollment.getId(), status, DeviceCheckInValidatorLogConstant.RULE_STATUS);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 a DeclarativeManagement check-in on an enrollment that is neither ACTIVE nor a
     * renewal.
     *
     * Bigger picture:
     * Ulak turns declarative management on only for a managed Mac. A renewal reaches ACTIVE on its first
     * signed message of any kind, because macOS may switch to the new certificate without sending
     * Authenticate; a first enrollment that never sent its TokenUpdate is not managed yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param enrollment the signer's enrollment, re-read
     * @throws UnauthorizedException when the enrollment's state does not allow declarative management
     */
    public void ensureDeclarativeManagementAllowed(DeviceEnrollment enrollment) {
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE && enrollment.getRenewsEnrollmentId() == null) {
            throw refuse(enrollment.getId(), DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT,
                    DeviceCheckInValidatorLogConstant.RULE_STATUS);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 a status report on a command the Mac was not given.
     *
     * Bigger picture:
     * A report is accepted only for a command of the signer's own enrollment and organization that was
     * sent and not answered yet, or that expired after it was sent, so a late acknowledgement still
     * counts. An unknown CommandUUID, a command of another Mac or enrollment, and a replayed report on a
     * command already answered all change nothing. The log line names the CommandUUID, never the body.
     * Idle reports on no command and always passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param reportedCommand the command of the enrollment with the reported CommandUUID, if any
     * @param message         the connect message
     * @param enrollmentId    the signer's enrollment
     * @throws UnauthorizedException when the report names no command awaiting the Mac's answer
     */
    public void ensureCommandAwaitingReport(Optional<DeviceCommand> reportedCommand, DeviceConnectMessage message,
            UUID enrollmentId) {
        if (message.status() == DeviceConnectStatus.IDLE) {
            return;
        }
        boolean awaitingReport = reportedCommand.isPresent()
                && (reportedCommand.get().getStatus() == DeviceCommandStatus.SENT
                || (reportedCommand.get().getStatus() == DeviceCommandStatus.EXPIRED
                && reportedCommand.get().getSentAt() != null));
        if (!awaitingReport) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeviceCheckInValidatorLogConstant.REPORT_REFUSED,
                    enrollmentId, message.status(), message.commandUuid());
            throw new UnauthorizedException();
        }
    }

    /**
     * Purpose:
     * Refuses with 401 a CheckOut on an enrollment that is neither ACTIVE nor a renewal.
     *
     * Bigger picture:
     * Only a renewal reaches ACTIVE on a message other than TokenUpdate, so a first enrollment that never
     * became ACTIVE has no management to end.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param enrollment the signer's enrollment
     * @throws UnauthorizedException when the enrollment's state does not allow a CheckOut
     */
    public void ensureCheckOutAllowed(DeviceEnrollment enrollment) {
        if (enrollment.getStatus() != DeviceEnrollmentStatus.ACTIVE && enrollment.getRenewsEnrollmentId() == null) {
            throw refuse(enrollment.getId(), DeviceCheckInMessageType.CHECK_OUT,
                    DeviceCheckInValidatorLogConstant.RULE_STATUS);
        }
    }

    /**
     * Purpose:
     * Refuses with 401 the promotion of a renewal whose renewed enrollment is not the device's ACTIVE one
     * or was attested by another Mac.
     *
     * Bigger picture:
     * An enrollment that is ACTIVE already promotes nothing, and one that renews none is a first
     * enrollment; both pass.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param device           the locked device
     * @param enrollment       the signer's enrollment
     * @param activeEnrollment the device's ACTIVE enrollment that the promotion ends, if any
     * @param messageType      the promoting message
     * @throws UnauthorizedException when the renewal does not renew the device's ACTIVE enrollment
     */
    public void ensureRenewsActiveEnrollment(Device device, DeviceEnrollment enrollment,
            Optional<DeviceEnrollment> activeEnrollment, DeviceMessageKind messageType) {
        if (enrollment.getStatus() == DeviceEnrollmentStatus.ACTIVE || enrollment.getRenewsEnrollmentId() == null) {
            return;
        }
        if (activeEnrollment.isEmpty()
                || !activeEnrollment.get().getId().equals(enrollment.getRenewsEnrollmentId())
                || !activeEnrollment.get().getAttestedSerialNumber().equals(enrollment.getAttestedSerialNumber())
                || !activeEnrollment.get().getAttestedUdid().equals(enrollment.getAttestedUdid())
                || !Objects.equals(device.getSerialNumber(), enrollment.getAttestedSerialNumber())) {
            throw refuse(enrollment.getId(), messageType, DeviceCheckInValidatorLogConstant.RULE_RENEWED_ENROLLMENT);
        }
    }

    // Logs the broken rule by name only and builds the 401, whose body is the same whatever the rule.
    private UnauthorizedException refuse(UUID enrollmentId, DeviceMessageKind messageType, String rule) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeviceCheckInValidatorLogConstant.MESSAGE_REFUSED,
                enrollmentId, messageType, rule);
        return new UnauthorizedException();
    }
}
