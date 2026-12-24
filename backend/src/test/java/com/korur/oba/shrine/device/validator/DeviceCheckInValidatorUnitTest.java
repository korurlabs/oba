package com.korur.oba.shrine.device.validator;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.enums.LogLayer;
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
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;

/**
 * Unit tests of the check-in refusals: each rule of the enrollment state machine, decided from the values
 * the service read.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Refusing a Mac's check-in")
class DeviceCheckInValidatorUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID DEVICE_ID = UUID.randomUUID();
    private static final String TOPIC = "com.apple.mgmt.External.test-topic";
    private static final String SERIAL = "C02TESTSERIAL";
    private static final String UDID = "UDID-OF-THE-TEST-MAC";

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DeviceCheckInValidator deviceCheckInValidator;

    private static DeviceEnrollment enrollment(DeviceEnrollmentStatus status, UUID renewsEnrollmentId) {
        DeviceEnrollment enrollment = DeviceEnrollment.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(DEVICE_ID)
                .status(status)
                .attestedSerialNumber(SERIAL)
                .attestedUdid(UDID)
                .renewsEnrollmentId(renewsEnrollmentId)
                .build();
        enrollment.setId(UUID.randomUUID());
        return enrollment;
    }

    private static Device device() {
        Device device = Device.builder().organizationId(ORGANIZATION_ID).serialNumber(SERIAL).build();
        device.setId(DEVICE_ID);
        return device;
    }

    private static DeviceCheckInMessage message(DeviceCheckInMessageType messageType, String topic,
            boolean userChannel) {
        return new DeviceCheckInMessage(messageType, topic, SERIAL, UDID, null, null, null, null, null, null, false,
                userChannel, null, null);
    }

    private static DeviceCheckInMessage authenticate(String serialNumber, String udid) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.AUTHENTICATE, TOPIC, serialNumber, udid, null, null,
                null, null, null, null, false, false, null, null);
    }

    private static AppleDeviceConnection connection(String topic) {
        return new AppleDeviceConnection(UUID.randomUUID(), ORGANIZATION_ID, false, null, topic);
    }

    @Nested
    @DisplayName("ensureDeviceChannel")
    class EnsureDeviceChannel {

        @Test
        @DisplayName("A message of the device channel passes and logs nothing")
        void deviceChannel_passes() {
            // Arrange
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.TOKEN_UPDATE, TOPIC, false);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureDeviceChannel(message, UUID.randomUUID()));
            verifyNoInteractions(loggingService);
        }

        @Test
        @DisplayName("UserAuthenticate answers 410 DEV_STA_003")
        void userAuthenticate_throwsGone() {
            // Arrange
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.USER_AUTHENTICATE, TOPIC, false);

            // Act
            GoneException refusal = assertThrows(GoneException.class,
                    () -> deviceCheckInValidator.ensureDeviceChannel(message, UUID.randomUUID()));

            // Assert
            assertEquals(HttpStatus.GONE, refusal.getStatusCode());
            assertEquals(ExceptionDomainDeviceError.STA_DEVICE_USER_CHANNEL_UNSUPPORTED.getCode(),
                    refusal.getErrorCode());
        }

        @Test
        @DisplayName("A TokenUpdate naming a user answers 410")
        void tokenUpdateOfUser_throwsGone() {
            // Arrange
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.TOKEN_UPDATE, TOPIC, true);

            // Act and Assert
            assertThrows(GoneException.class,
                    () -> deviceCheckInValidator.ensureDeviceChannel(message, UUID.randomUUID()));
        }
    }

    @Nested
    @DisplayName("ensureTopicOfConnection")
    class EnsureTopicOfConnection {

        @Test
        @DisplayName("The connection's own push topic passes")
        void sameTopic_passes() {
            // Arrange
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.TOKEN_UPDATE, TOPIC, false);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureTopicOfConnection(Optional.of(connection(TOPIC)),
                    message, UUID.randomUUID()));
        }

        @Test
        @DisplayName("Another topic answers 401 and logs the rule by name only")
        void otherTopic_throwsUnauthorized() {
            // Arrange
            UUID enrollmentId = UUID.randomUUID();
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.TOKEN_UPDATE, "com.apple.mgmt.other",
                    false);

            // Act
            UnauthorizedException refusal = assertThrows(UnauthorizedException.class,
                    () -> deviceCheckInValidator.ensureTopicOfConnection(Optional.of(connection(TOPIC)), message,
                            enrollmentId));

            // Assert
            assertEquals(HttpStatus.UNAUTHORIZED, refusal.getStatusCode());
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(DeviceCheckInValidatorLogConstant.MESSAGE_REFUSED), eq(enrollmentId),
                    eq(DeviceCheckInMessageType.TOKEN_UPDATE), eq(DeviceCheckInValidatorLogConstant.RULE_TOPIC));
        }

        @Test
        @DisplayName("A connection without a push topic answers 401")
        void connectionWithoutTopic_throwsUnauthorized() {
            // Arrange
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.AUTHENTICATE, TOPIC, false);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureTopicOfConnection(
                    Optional.of(connection(null)), message, UUID.randomUUID()));
        }

        @Test
        @DisplayName("A connection that is gone answers 401")
        void connectionGone_throwsUnauthorized() {
            // Arrange
            DeviceCheckInMessage message = message(DeviceCheckInMessageType.AUTHENTICATE, TOPIC, false);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureTopicOfConnection(
                    Optional.empty(), message, UUID.randomUUID()));
        }
    }

    @Nested
    @DisplayName("ensureDeviceExists")
    class EnsureDeviceExists {

        @Test
        @DisplayName("A locked device is returned")
        void deviceFound_returnsDevice() {
            // Arrange
            Device device = device();

            // Act
            Device found = deviceCheckInValidator.ensureDeviceExists(Optional.of(device), UUID.randomUUID(),
                    DeviceCheckInMessageType.CHECK_OUT);

            // Assert
            assertSame(device, found);
        }

        @Test
        @DisplayName("A missing or deleted device answers 401")
        void deviceGone_throwsUnauthorized() {
            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureDeviceExists(
                    Optional.empty(), UUID.randomUUID(), DeviceCheckInMessageType.CHECK_OUT));
        }
    }

    @Nested
    @DisplayName("ensureEnrollmentOfDevice")
    class EnsureEnrollmentOfDevice {

        @Test
        @DisplayName("The signer's live enrollment of its device is returned")
        void enrollmentOfDevice_returnsEnrollment() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            UlakDevicePrincipal principal = new UlakDevicePrincipal(ORGANIZATION_ID, UUID.randomUUID(), DEVICE_ID,
                    enrollment.getId());

            // Act
            DeviceEnrollment found = deviceCheckInValidator.ensureEnrollmentOfDevice(Optional.of(enrollment),
                    principal, DeviceCheckInMessageType.TOKEN_UPDATE);

            // Assert
            assertSame(enrollment, found);
        }

        @Test
        @DisplayName("An enrollment that became INACTIVE answers 401")
        void inactiveEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.INACTIVE, null);
            UlakDevicePrincipal principal = new UlakDevicePrincipal(ORGANIZATION_ID, UUID.randomUUID(), DEVICE_ID,
                    enrollment.getId());

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureEnrollmentOfDevice(
                    Optional.of(enrollment), principal, DeviceCheckInMessageType.TOKEN_UPDATE));
        }

        @Test
        @DisplayName("An enrollment of another device than the signer's answers 401")
        void otherDevice_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            UlakDevicePrincipal principal = new UlakDevicePrincipal(ORGANIZATION_ID, UUID.randomUUID(),
                    UUID.randomUUID(), enrollment.getId());

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureEnrollmentOfDevice(
                    Optional.of(enrollment), principal, DeviceCheckInMessageType.TOKEN_UPDATE));
        }

        @Test
        @DisplayName("A missing enrollment answers 401")
        void enrollmentGone_throwsUnauthorized() {
            // Arrange
            UlakDevicePrincipal principal = new UlakDevicePrincipal(ORGANIZATION_ID, UUID.randomUUID(), DEVICE_ID,
                    UUID.randomUUID());

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureEnrollmentOfDevice(
                    Optional.empty(), principal, DeviceCheckInMessageType.TOKEN_UPDATE));
        }
    }

    @Nested
    @DisplayName("ensureAuthenticateAllowed")
    class EnsureAuthenticateAllowed {

        @Test
        @DisplayName("A PENDING enrollment takes Authenticate")
        void pendingEnrollment_passes() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureAuthenticateAllowed(enrollment));
        }

        @Test
        @DisplayName("An ACTIVE enrollment answers 401 to Authenticate")
        void activeEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> deviceCheckInValidator.ensureAuthenticateAllowed(enrollment));
        }
    }

    @Nested
    @DisplayName("ensureAttestedIdentity")
    class EnsureAttestedIdentity {

        @Test
        @DisplayName("The attested serial number and UDID pass")
        void attestedMac_passes() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureAttestedIdentity(enrollment,
                    authenticate(SERIAL, UDID)));
        }

        @Test
        @DisplayName("Another UDID answers 401")
        void otherUdid_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureAttestedIdentity(
                    enrollment, authenticate(SERIAL, "ANOTHER-UDID")));
        }

        @Test
        @DisplayName("Another serial number answers 401")
        void otherSerial_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureAttestedIdentity(
                    enrollment, authenticate("C02OTHERSERIAL", UDID)));
        }
    }

    @Nested
    @DisplayName("ensureTokenUpdateAllowed")
    class EnsureTokenUpdateAllowed {

        @Test
        @DisplayName("An AUTHENTICATED first enrollment takes its first TokenUpdate")
        void authenticatedEnrollment_passes() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureTokenUpdateAllowed(enrollment));
        }

        @Test
        @DisplayName("A PENDING renewal takes a TokenUpdate without Authenticate")
        void pendingRenewal_passes() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, UUID.randomUUID());

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureTokenUpdateAllowed(enrollment));
        }

        @Test
        @DisplayName("A PENDING first enrollment answers 401")
        void pendingFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> deviceCheckInValidator.ensureTokenUpdateAllowed(enrollment));
        }
    }

    @Nested
    @DisplayName("ensureCheckOutAllowed")
    class EnsureCheckOutAllowed {

        @Test
        @DisplayName("An ACTIVE enrollment takes CheckOut")
        void activeEnrollment_passes() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureCheckOutAllowed(enrollment));
        }

        @Test
        @DisplayName("An unpromoted renewal takes CheckOut, which promotes it first")
        void pendingRenewal_passes() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.PENDING, UUID.randomUUID());

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureCheckOutAllowed(enrollment));
        }

        @Test
        @DisplayName("An AUTHENTICATED first enrollment answers 401")
        void authenticatedFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment enrollment = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureCheckOutAllowed(enrollment));
        }
    }

    @Nested
    @DisplayName("ensureRenewsActiveEnrollment")
    class EnsureRenewsActiveEnrollment {

        @Test
        @DisplayName("A renewal of the device's ACTIVE enrollment of the same Mac passes")
        void renewalOfActiveEnrollment_passes() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, active.getId());

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureRenewsActiveEnrollment(device(), renewal,
                    Optional.of(active), DeviceCheckInMessageType.TOKEN_UPDATE));
        }

        @Test
        @DisplayName("A first enrollment renews nothing and passes")
        void firstEnrollment_passes() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureRenewsActiveEnrollment(device(), authenticated,
                    Optional.empty(), DeviceCheckInMessageType.TOKEN_UPDATE));
        }

        @Test
        @DisplayName("A renewal whose renewed enrollment is no longer ACTIVE answers 401")
        void renewedEnrollmentGone_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, UUID.randomUUID());

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureRenewsActiveEnrollment(
                    device(), renewal, Optional.empty(), DeviceCheckInMessageType.TOKEN_UPDATE));
        }

        @Test
        @DisplayName("A renewal of an enrollment attested by another Mac answers 401")
        void renewalOfOtherMac_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            active.setAttestedUdid("UDID-OF-ANOTHER-MAC");
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, active.getId());

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureRenewsActiveEnrollment(
                    device(), renewal, Optional.of(active), DeviceCheckInMessageType.CHECK_OUT));
        }
    }

    private static DeviceCommand command(DeviceCommandStatus status, Instant sentAt) {
        return DeviceCommand.builder().commandUuid(UUID.randomUUID()).status(status).sentAt(sentAt).build();
    }

    private static DeviceConnectMessage report(DeviceConnectStatus status, UUID commandUuid) {
        return new DeviceConnectMessage(status, commandUuid, null, null);
    }

    @Nested
    @DisplayName("ensureConnectAllowed")
    class EnsureConnectAllowed {

        @Test
        @DisplayName("An ACTIVE enrollment and a renewal not promoted yet may connect")
        void activeOrRenewal_passes() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, UUID.randomUUID());

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureConnectAllowed(active, DeviceConnectStatus.IDLE));
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureConnectAllowed(renewal, DeviceConnectStatus.IDLE));
        }

        @Test
        @DisplayName("A first enrollment that is not ACTIVE yet answers 401")
        void pendingFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> deviceCheckInValidator.ensureConnectAllowed(pending, DeviceConnectStatus.IDLE));
        }
    }

    @Nested
    @DisplayName("ensureCommandAwaitingReport")
    class EnsureCommandAwaitingReport {

        @Test
        @DisplayName("Idle reports on no command and passes")
        void idle_passes() {
            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureCommandAwaitingReport(Optional.empty(),
                    report(DeviceConnectStatus.IDLE, null), UUID.randomUUID()));
        }

        @Test
        @DisplayName("A report on a SENT command, or one that expired after it was sent, passes")
        void sentOrExpiredAfterSending_passes() {
            // Arrange
            DeviceCommand sent = command(DeviceCommandStatus.SENT, Instant.now());
            DeviceCommand expired = command(DeviceCommandStatus.EXPIRED, Instant.now());

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureCommandAwaitingReport(Optional.of(sent),
                    report(DeviceConnectStatus.ACKNOWLEDGED, sent.getCommandUuid()), UUID.randomUUID()));
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureCommandAwaitingReport(Optional.of(expired),
                    report(DeviceConnectStatus.ACKNOWLEDGED, expired.getCommandUuid()), UUID.randomUUID()));
        }

        @Test
        @DisplayName("A report on an unknown command answers 401 and logs the CommandUUID")
        void unknownCommand_throwsUnauthorizedAndLogs() {
            // Arrange
            UUID enrollmentId = UUID.randomUUID();
            UUID commandUuid = UUID.randomUUID();

            // Act
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureCommandAwaitingReport(
                    Optional.empty(), report(DeviceConnectStatus.ACKNOWLEDGED, commandUuid), enrollmentId));

            // Assert
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(DeviceCheckInValidatorLogConstant.REPORT_REFUSED), eq(enrollmentId),
                    eq(DeviceConnectStatus.ACKNOWLEDGED), eq(commandUuid));
        }

        @Test
        @DisplayName("A report on a command that was never sent, or expired unsent, answers 401")
        void unsentCommand_throwsUnauthorized() {
            // Arrange
            DeviceCommand queued = command(DeviceCommandStatus.QUEUED, null);
            DeviceCommand expiredUnsent = command(DeviceCommandStatus.EXPIRED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureCommandAwaitingReport(
                    Optional.of(queued), report(DeviceConnectStatus.NOT_NOW, queued.getCommandUuid()),
                    UUID.randomUUID()));
            assertThrows(UnauthorizedException.class, () -> deviceCheckInValidator.ensureCommandAwaitingReport(
                    Optional.of(expiredUnsent), report(DeviceConnectStatus.ERROR, expiredUnsent.getCommandUuid()),
                    UUID.randomUUID()));
        }
    }

    @Nested
    @DisplayName("ensureDeclarativeManagementAllowed")
    class EnsureDeclarativeManagementAllowed {

        @Test
        @DisplayName("An ACTIVE enrollment may take declarative management")
        void activeEnrollment_passes() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureDeclarativeManagementAllowed(active));
        }

        @Test
        @DisplayName("A renewal not promoted yet may take declarative management, which promotes it")
        void pendingRenewal_passes() {
            // Arrange
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, UUID.randomUUID());

            // Act and Assert
            assertDoesNotThrow(() -> deviceCheckInValidator.ensureDeclarativeManagementAllowed(renewal));
        }

        @Test
        @DisplayName("A first enrollment that is not ACTIVE yet answers 401")
        void authenticatedFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> deviceCheckInValidator.ensureDeclarativeManagementAllowed(authenticated));
        }
    }
}
