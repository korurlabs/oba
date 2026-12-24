package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalAnswers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.dto.payload.UlakDevicePushPayload;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Pins how another feature queues an MDM command for a Mac: for the device's ACTIVE enrollment only,
 * under the device-row lock, with the payload stored encrypted and never logged.
 *
 * Bigger picture:
 * The baseline, lock, erase and inventory features all queue through this one method, so a command
 * queued for the wrong identity, for another tenant's device or with its secrets in clear would reach
 * every one of them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Queueing device commands")
class DeviceCommandServiceImplUnitTest {

    private static final String PAYLOAD = "<plist><dict><key>RequestType</key><string>DeviceLock</string>"
            + "<key>PIN</key><string>482913</string></dict></plist>";

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac the command is for.
    private final UUID deviceId = UUID.randomUUID();

    // Answers and locks the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Answers the ACTIVE enrollment of the device.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Not read by command queueing.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Stores the command.
    @Mock
    private DeviceCommandRepository deviceCommandRepository;

    // Takes the push event of a queued command.
    @Mock
    private OutboxEventService outboxEventService;

    // Takes the logs; one test checks that the payload never reaches them.
    @Mock
    private LoggingService loggingService;

    // Encrypts with a fixed test key, so a test can decrypt what was stored.
    private final AESEncryptionService aesEncryptionService =
            new AESEncryptionService("unit-test-encryption-secret-0123");

    // The service under test.
    private DeviceCommandServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        DeviceValidator deviceValidator = new DeviceValidator(deviceRepository, deviceEnrollmentRepository,
                deviceEnrollmentRequestRepository, mock(DeviceProfileRepository.class), loggingService);
        service = new DeviceCommandServiceImpl(deviceCommandRepository, deviceEnrollmentRepository,
                outboxEventService, deviceValidator, aesEncryptionService, loggingService);
    }

    /**
     * Purpose:
     * A live device of the organization, as the device-row lock returns it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the device
     */
    private Device aDevice() {
        return Device.builder().id(deviceId).organizationId(organizationId).serialNumber("C02TEST0001").build();
    }

    /**
     * Purpose:
     * The ACTIVE enrollment of the device.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the enrollment
     */
    private DeviceEnrollment anActiveEnrollment() {
        return DeviceEnrollment.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .deviceId(deviceId)
                .status(DeviceEnrollmentStatus.ACTIVE)
                .build();
    }

    /**
     * Purpose:
     * Arranges a Mac of the organization that is managed under the given ACTIVE enrollment, with the
     * store returning what it is given.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param activeEnrollment the enrollment the device is managed under
     */
    private void aManagedMacWith(DeviceEnrollment activeEnrollment) {
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                .thenReturn(Optional.of(aDevice()));
        when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(activeEnrollment));
        when(deviceCommandRepository.save(any(DeviceCommand.class))).thenAnswer(AdditionalAnswers.returnsFirstArg());
    }

    /**
     * Purpose:
     * Queueing a command for a device of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Queueing a command for a Mac")
    class Enqueue {

        /**
         * Purpose:
         * A command for a managed Mac is stored QUEUED for its ACTIVE enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A command for a managed Mac is stored QUEUED for its ACTIVE enrollment")
        void managedMac_commandIsQueuedForItsActiveEnrollment() {
            // Arrange
            // The Mac is managed under an ACTIVE enrollment.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);

            // Act: a feature queues a DeviceLock for it.
            DeviceCommand queuedCommand = service.enqueue(organizationId, deviceId,
                    DeviceCommandRequestType.DEVICE_LOCK, PAYLOAD);

            // Assert
            // The command waits in the queue, for this enrollment of this device and organization.
            assertThat(queuedCommand.getStatus()).isEqualTo(DeviceCommandStatus.QUEUED);
            assertThat(queuedCommand.getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            assertThat(queuedCommand.getDeviceId()).isEqualTo(deviceId);
            assertThat(queuedCommand.getOrganizationId()).isEqualTo(organizationId);
            assertThat(queuedCommand.getRequestType()).isEqualTo(DeviceCommandRequestType.DEVICE_LOCK);
            // It carries a CommandUUID the Mac will answer with.
            assertThat(queuedCommand.getCommandUuid()).isNotNull();
            // It was stored.
            verify(deviceCommandRepository).save(queuedCommand);
        }

        @Test
        @DisplayName("Queueing asks for a push to the ACTIVE enrollment through the outbox, with ids only")
        void managedMac_pushIsRequestedThroughTheOutbox() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);

            // Act
            service.enqueue(organizationId, deviceId, DeviceCommandRequestType.DEVICE_LOCK, PAYLOAD);

            // Assert: one Apple push event names the organization and the enrollment, nothing else.
            ArgumentCaptor<OutboxCreateDTO> event = ArgumentCaptor.forClass(OutboxCreateDTO.class);
            verify(outboxEventService).create(event.capture());
            assertThat(event.getValue().outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_PUSH);
            assertThat(event.getValue().connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.APPLE);
            assertThat(event.getValue().payload())
                    .isEqualTo(new UlakDevicePushPayload(organizationId, activeEnrollment.getId()));
        }

        /**
         * Purpose:
         * The device row is locked before the enrollment is read, so no parallel change ends the
         * enrollment before the command is stored.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The device is locked before its ACTIVE enrollment is read")
        void managedMac_isLockedBeforeItsEnrollmentIsRead() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            aManagedMacWith(anActiveEnrollment());

            // Act: a feature queues a SecurityInfo for it.
            service.enqueue(organizationId, deviceId, DeviceCommandRequestType.SECURITY_INFO, PAYLOAD);

            // Assert: the lock came first, then the enrollment read.
            InOrder order = inOrder(deviceRepository, deviceEnrollmentRepository);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceEnrollmentRepository).findByDeviceIdAndOrganizationIdAndStatus(deviceId,
                    organizationId, DeviceEnrollmentStatus.ACTIVE);
        }

        /**
         * Purpose:
         * A Mac with no ACTIVE enrollment has nobody to send a command to.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A Mac with no ACTIVE enrollment is refused and nothing is stored")
        void macWithoutActiveEnrollment_isRefused() {
            // Arrange
            // The device exists but its enrollment ended.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(aDevice()));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());

            // Act and Assert: queueing is refused as a device that is not enrolled.
            assertThatThrownBy(() -> service.enqueue(organizationId, deviceId,
                    DeviceCommandRequestType.DEVICE_INFORMATION, PAYLOAD))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED.getCode());
            // Assert: no command was stored and no push requested.
            verify(deviceCommandRepository, never()).save(any(DeviceCommand.class));
            verifyNoInteractions(outboxEventService);
        }

        /**
         * Purpose:
         * A device of another organization reads as missing, so its id reveals nothing to another
         * tenant and no command is queued for it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device of another organization is refused as not found and nothing is stored")
        void deviceOfAnotherOrganization_isRefusedAsNotFound() {
            // Arrange: the organization has no device with the id; it belongs to another organization.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: queueing is refused as a missing device.
            assertThatThrownBy(() -> service.enqueue(organizationId, deviceId,
                    DeviceCommandRequestType.ERASE_DEVICE, PAYLOAD))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode());
            // Assert: no enrollment was read and no command was stored.
            verifyNoInteractions(deviceEnrollmentRepository);
            verifyNoInteractions(deviceCommandRepository);
        }

        /**
         * Purpose:
         * The payload can carry secrets of the Mac, so it is stored only encrypted.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The payload is stored encrypted, never in clear")
        void payload_isStoredEncrypted() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            aManagedMacWith(anActiveEnrollment());

            // Act: a feature queues a DeviceLock whose payload holds the unlock PIN.
            DeviceCommand queuedCommand = service.enqueue(organizationId, deviceId,
                    DeviceCommandRequestType.DEVICE_LOCK, PAYLOAD);

            // Assert
            // The stored value does not hold the plist or the PIN.
            assertThat(queuedCommand.getPayloadPlistEncrypted()).isNotEqualTo(PAYLOAD).doesNotContain("482913");
            // It decrypts back to the payload the feature gave.
            assertThat(aesEncryptionService.decrypt(queuedCommand.getPayloadPlistEncrypted())).isEqualTo(PAYLOAD);
        }

        /**
         * Purpose:
         * The payload can carry secrets of the Mac, so it never reaches a log line.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The payload never reaches a log line")
        void payload_isNeverLogged() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            aManagedMacWith(anActiveEnrollment());

            // Act: a feature queues a DeviceLock whose payload holds the unlock PIN.
            service.enqueue(organizationId, deviceId, DeviceCommandRequestType.DEVICE_LOCK, PAYLOAD);

            // Assert: no argument of any log call holds the payload or the PIN.
            List<String> loggedArguments = loggedArguments();
            assertThat(loggedArguments).isNotEmpty();
            for (String loggedArgument : loggedArguments) {
                assertThat(loggedArgument).doesNotContain("482913");
            }
        }
    }

    @Nested
    @DisplayName("Queueing a profile command for a Mac")
    class EnqueueProfileCommand {

        @Test
        @DisplayName("A profile command names its profile and is queued like any other command")
        void profileCommand_namesItsProfile() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);

            // Act
            DeviceCommand queuedCommand = service.enqueueProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.INSTALL_PROFILE, PAYLOAD, "com.korur.ulak.passcode", true);

            // Assert: the history tells which profile the command acts on, and the push is requested.
            assertThat(queuedCommand.getProfileIdentifier()).isEqualTo("com.korur.ulak.passcode");
            assertThat(queuedCommand.getStatus()).isEqualTo(DeviceCommandStatus.QUEUED);
            assertThat(queuedCommand.getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            verify(outboxEventService).create(any());
        }

        @Test
        @DisplayName("A command queued without a profile names none")
        void plainCommand_namesNoProfile() {
            // Arrange
            aManagedMacWith(anActiveEnrollment());

            // Act
            DeviceCommand queuedCommand = service.enqueue(organizationId, deviceId,
                    DeviceCommandRequestType.SECURITY_INFO, PAYLOAD);

            // Assert
            assertThat(queuedCommand.getProfileIdentifier()).isNull();
        }
    }

    @Nested
    @DisplayName("Queueing a command without its own push, and pushing once")
    class EnqueueProfileCommandWithoutPushAndRequestPush {

        @Test
        @DisplayName("A command queued without a push is stored QUEUED and creates no outbox event")
        void noPushAfterCommit_storesTheCommandAndCreatesNoPush() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);

            // Act
            DeviceCommand queuedCommand = service.enqueueProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.INSTALL_PROFILE, PAYLOAD, "com.korur.ulak.passcode", false);

            // Assert: the command waits for the enrollment and names its profile, and no push was asked for.
            assertThat(queuedCommand.getStatus()).isEqualTo(DeviceCommandStatus.QUEUED);
            assertThat(queuedCommand.getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            assertThat(queuedCommand.getProfileIdentifier()).isEqualTo("com.korur.ulak.passcode");
            verify(deviceCommandRepository).save(queuedCommand);
            verifyNoInteractions(outboxEventService);
        }

        @Test
        @DisplayName("A push request creates one Apple push event naming the organization and the enrollment")
        void requestPush_createsOnePushEvent() {
            // Arrange
            UUID enrollmentId = UUID.randomUUID();

            // Act
            service.requestPush(organizationId, enrollmentId);

            // Assert: one event with ids only.
            ArgumentCaptor<OutboxCreateDTO> event = ArgumentCaptor.forClass(OutboxCreateDTO.class);
            verify(outboxEventService).create(event.capture());
            assertThat(event.getValue().outboxEventType()).isEqualTo(OutboxEventType.ULAK_DEVICE_PUSH);
            assertThat(event.getValue().connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.APPLE);
            assertThat(event.getValue().payload()).isEqualTo(new UlakDevicePushPayload(organizationId, enrollmentId));
        }
    }

    @Nested
    @DisplayName("Queueing an OWNER's profile command for a Mac")
    class EnqueueRequestedProfileCommand {

        @Test
        @DisplayName("The command is stored with its profile, who asked and its deadline")
        void managedMac_profileCommandIsStoredWithRequesterAndDeadline() {
            // Arrange: the Mac is managed under an ACTIVE enrollment, and the store keeps what it is given.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);
            UUID ownerId = UUID.randomUUID();
            Instant deadlineAt = Instant.parse("2026-12-29T10:00:00Z");

            // Act: an OWNER asks for the removal of the enrollment profile.
            service.enqueueRequestedProfileCommand(organizationId, deviceId, DeviceCommandRequestType.REMOVE_PROFILE,
                    PAYLOAD, "com.korur.ulak.enrollment", ownerId, deadlineAt, true);

            // Assert: the command handed to the store already names the profile, the requester and the deadline.
            ArgumentCaptor<DeviceCommand> saved = ArgumentCaptor.forClass(DeviceCommand.class);
            verify(deviceCommandRepository).save(saved.capture());
            assertThat(saved.getValue().getProfileIdentifier()).isEqualTo("com.korur.ulak.enrollment");
            assertThat(saved.getValue().getRequestedByUserId()).isEqualTo(ownerId);
            assertThat(saved.getValue().getDeadlineAt()).isEqualTo(deadlineAt);
            assertThat(saved.getValue().getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            verify(outboxEventService).create(any(OutboxCreateDTO.class));
        }

        @Test
        @DisplayName("A Mac without an ACTIVE enrollment is refused with 409 and nothing is stored")
        void macWithoutActiveEnrollment_isRefused() {
            // Arrange: the device exists but is not managed.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(aDevice()));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());

            // Act and Assert: the request is refused before anything is stored or pushed.
            assertThatThrownBy(() -> service.enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.REMOVE_PROFILE, PAYLOAD, "com.korur.ulak.enrollment",
                    UUID.randomUUID(), Instant.parse("2026-12-29T10:00:00Z"), true))
                    .isInstanceOf(ConflictException.class);
            verify(deviceCommandRepository, never()).save(any(DeviceCommand.class));
            verify(outboxEventService, never()).create(any(OutboxCreateDTO.class));
        }
    }

    /**
     * Purpose:
     * Queueing a command that acts on no profile, with the OWNER or ADMIN who asked or with none.
     */
    @Nested
    @DisplayName("Queueing a requested command for a Mac")
    class EnqueueRequestedCommand {

        @Test
        @DisplayName("The command is stored with who asked, no profile and no deadline, and the Mac is pushed")
        void managedMac_commandIsStoredWithRequester() {
            // Arrange: the Mac is managed under an ACTIVE enrollment, and the store keeps what it is given.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);
            UUID ownerId = UUID.randomUUID();

            // Act: an OWNER's reveal asks the Mac to rotate its FileVault key.
            service.enqueueRequestedCommand(organizationId, deviceId, DeviceCommandRequestType.ROTATE_FILEVAULT_KEY,
                    PAYLOAD, ownerId);

            // Assert: the command handed to the store already names the requester, and nothing else is set.
            ArgumentCaptor<DeviceCommand> saved = ArgumentCaptor.forClass(DeviceCommand.class);
            verify(deviceCommandRepository).save(saved.capture());
            assertThat(saved.getValue().getRequestType()).isEqualTo(DeviceCommandRequestType.ROTATE_FILEVAULT_KEY);
            assertThat(saved.getValue().getRequestedByUserId()).isEqualTo(ownerId);
            assertThat(saved.getValue().getProfileIdentifier()).isNull();
            assertThat(saved.getValue().getDeadlineAt()).isNull();
            assertThat(saved.getValue().getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            verify(outboxEventService).create(any(OutboxCreateDTO.class));
        }

        @Test
        @DisplayName("The command is stored QUEUED with who asked, and names no profile and no deadline")
        void managedMac_commandIsStoredWithItsRequester() {
            // Arrange: the Mac is managed under an ACTIVE enrollment, and the store keeps what it is given.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);
            UUID adminId = UUID.randomUUID();

            // Act: an admin asks the Mac for its device information.
            service.enqueueRequestedCommand(organizationId, deviceId, DeviceCommandRequestType.DEVICE_INFORMATION,
                    PAYLOAD, adminId);

            // Assert: the stored command names the admin, and neither a profile nor a deadline.
            ArgumentCaptor<DeviceCommand> saved = ArgumentCaptor.forClass(DeviceCommand.class);
            verify(deviceCommandRepository).save(saved.capture());
            DeviceCommand storedCommand = saved.getValue();
            assertThat(storedCommand.getRequestedByUserId()).isEqualTo(adminId);
            assertThat(storedCommand.getProfileIdentifier()).isNull();
            assertThat(storedCommand.getDeadlineAt()).isNull();
            assertThat(storedCommand.getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            verify(outboxEventService).create(any(OutboxCreateDTO.class));
        }

        @Test
        @DisplayName("A command Ulak queues on its own is stored QUEUED with no requester")
        void managedMac_commandWithoutRequesterIsStoredWithNone() {
            // Arrange: the Mac is managed under an ACTIVE enrollment, and the store keeps what it is given.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);

            // Act: the daily inventory asks the Mac for its security information, with no person behind it.
            service.enqueueRequestedCommand(organizationId, deviceId, DeviceCommandRequestType.SECURITY_INFO,
                    PAYLOAD, null);

            // Assert: the stored command is queued for the enrollment and names no requester.
            ArgumentCaptor<DeviceCommand> saved = ArgumentCaptor.forClass(DeviceCommand.class);
            verify(deviceCommandRepository).save(saved.capture());
            DeviceCommand storedCommand = saved.getValue();
            assertThat(storedCommand.getRequestedByUserId()).isNull();
            assertThat(storedCommand.getStatus()).isEqualTo(DeviceCommandStatus.QUEUED);
            assertThat(storedCommand.getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            verify(outboxEventService).create(any(OutboxCreateDTO.class));
        }
    }

    /**
     * Purpose:
     * Queueing an OWNER's lock or erase for a device of the organization.
     */
    @Nested
    @DisplayName("Queueing a lock or erase for a Mac")
    class EnqueueDeviceAction {

        @Test
        @DisplayName("A lock is stored QUEUED with who asked, its deadline and the PIN encrypted")
        void managedMac_lockIsQueuedWithRequesterDeadlineAndEncryptedPin() {
            // Arrange: the Mac is managed under an ACTIVE enrollment.
            DeviceEnrollment activeEnrollment = anActiveEnrollment();
            aManagedMacWith(activeEnrollment);
            UUID ownerId = UUID.randomUUID();
            Instant deadlineAt = Instant.parse("2026-12-28T09:30:00Z");

            // Act: an OWNER locks it.
            DeviceCommand queuedCommand = service.enqueueDeviceAction(organizationId, deviceId,
                    DeviceCommandRequestType.DEVICE_LOCK, PAYLOAD, "482913", ownerId, deadlineAt);

            // Assert: the command waits for this enrollment and records the request.
            assertThat(queuedCommand.getStatus()).isEqualTo(DeviceCommandStatus.QUEUED);
            assertThat(queuedCommand.getEnrollmentId()).isEqualTo(activeEnrollment.getId());
            assertThat(queuedCommand.getRequestedByUserId()).isEqualTo(ownerId);
            assertThat(queuedCommand.getDeadlineAt()).isEqualTo(deadlineAt);
            // The PIN is stored only encrypted, and opens to the PIN.
            assertThat(queuedCommand.getLockPinEncrypted()).doesNotContain("482913");
            assertThat(aesEncryptionService.decrypt(queuedCommand.getLockPinEncrypted())).isEqualTo("482913");
            // The Mac is pushed after the commit, and nothing of the PIN is logged.
            verify(outboxEventService).create(any(OutboxCreateDTO.class));
            for (String loggedArgument : loggedArguments()) {
                assertThat(loggedArgument).doesNotContain("482913");
            }
        }

        @Test
        @DisplayName("A Mac without an ACTIVE enrollment is refused with 409 and nothing is stored")
        void macWithoutActiveEnrollment_isRefused() {
            // Arrange: the device exists but is not managed.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(aDevice()));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.enqueueDeviceAction(organizationId, deviceId,
                    DeviceCommandRequestType.ERASE_DEVICE, PAYLOAD, "482913", UUID.randomUUID(), Instant.now()))
                    .isInstanceOf(ConflictException.class);
            verify(deviceCommandRepository, never()).save(any(DeviceCommand.class));
            verify(outboxEventService, never()).create(any(OutboxCreateDTO.class));
        }
    }

    /**
     * Purpose:
     * Forgetting a push token Apple refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Clearing a push token Apple refused")
    class ClearRejectedPushToken {

        @Test
        @DisplayName("The refused token is cleared while the enrollment still holds it")
        void enrollmentStillHoldsTheToken_isCleared() {
            // Arrange
            UUID enrollmentId = UUID.randomUUID();
            when(deviceEnrollmentRepository.clearPushToken(enrollmentId, organizationId, "refused-token"))
                    .thenReturn(1);

            // Act and Assert
            assertThat(service.clearRejectedPushToken(organizationId, enrollmentId, "refused-token")).isTrue();
        }

        @Test
        @DisplayName("A token the Mac sent since the push is kept")
        void enrollmentHoldsANewerToken_isKept() {
            // Arrange: the conditional update matches nothing.
            UUID enrollmentId = UUID.randomUUID();
            when(deviceEnrollmentRepository.clearPushToken(enrollmentId, organizationId, "refused-token"))
                    .thenReturn(0);

            // Act and Assert
            assertThat(service.clearRejectedPushToken(organizationId, enrollmentId, "refused-token")).isFalse();
            assertThat(loggedArguments()).doesNotContain("refused-token");
        }
    }

    /**
     * Purpose:
     * Every argument passed to the logging service, as text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the arguments of every log call, the message constant included
     */
    private List<String> loggedArguments() {
        List<String> loggedArguments = new ArrayList<>();
        // Look at every call made to the logging service.
        for (Invocation invocation : Mockito.mockingDetails(loggingService).getInvocations()) {
            // Keep each argument, flattening the varargs the service receives.
            for (Object argument : invocation.getArguments()) {
                loggedArguments.add(String.valueOf(argument));
            }
        }
        return loggedArguments;
    }
}
