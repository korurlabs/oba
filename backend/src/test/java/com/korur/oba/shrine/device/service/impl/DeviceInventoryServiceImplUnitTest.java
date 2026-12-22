package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.mapper.DeviceMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceInstalledAppRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.validator.DeviceValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how a Mac's inventory answers are stored: under the device-row lock, with their read time, on
 * the device row, one row per kind, and only the allowlisted SecurityInfo fields.
 *
 * Bigger picture:
 * The Mac controls every value it reports. A secret stored as inventory, an enrolled serial replaced
 * by a report or an overlong value failing the acknowledgement would each break what the device page
 * and Kazan's device rule rely on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Recording a Mac's inventory")
class DeviceInventoryServiceImplUnitTest {

    // Stands for the CMS a Mac sends; plain words, so a leak into the inventory is easy to spot.
    private static final String REPORTED_CMS = "recovery-key-cms-that-must-never-be-printed";

    // The serial number the Mac enrolled with.
    private static final String ENROLLED_SERIAL = "C02ENROLLED1";

    // The moment the answer arrives.
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");

    // The organization the Mac belongs to.
    private final UUID organizationId = UUID.randomUUID();

    // The Mac that answers.
    private final UUID deviceId = UUID.randomUUID();

    // Answers and locks the device.
    @Mock
    private DeviceRepository deviceRepository;

    // Answers the ACTIVE enrollment.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Not read here; the validator needs it.
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;

    // Answers whether an inventory command still waits.
    @Mock
    private DeviceCommandRepository deviceCommandRepository;

    // Queues the inventory commands.
    @Mock
    private DeviceCommandService deviceCommandService;

    // Holds the inventory rows.
    @Mock
    private DeviceInventoryRepository deviceInventoryRepository;

    // Holds the installed apps.
    @Mock
    private DeviceInstalledAppRepository deviceInstalledAppRepository;

    // Takes the recovery key.
    @Mock
    private DeviceFileVaultKeyService deviceFileVaultKeyService;

    // Maps the queued commands to history rows.
    @Mock
    private DeviceMapper deviceMapper;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The Mac as stored before the answer.
    private Device device;

    // The service under test.
    private DeviceInventoryServiceImpl service;

    /**
     * Purpose:
     * Builds the service with the real validator over the mocked repositories and a fixed clock.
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
        service = new DeviceInventoryServiceImpl(deviceRepository, deviceEnrollmentRepository,
                deviceCommandRepository, deviceCommandService, deviceInventoryRepository, deviceInstalledAppRepository,
                deviceValidator, deviceFileVaultKeyService, deviceMapper, loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        device = Device.builder().id(deviceId).organizationId(organizationId).serialNumber(ENROLLED_SERIAL)
                .model("Mac13,1").osVersion("14.6").osBuild("23G80").name("Old name").build();
    }

    /**
     * Purpose:
     * Arranges the live Mac of the organization and the inventory row it already has of the kind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param kind          the kind of answer
     * @param storedAnswer the row of that kind, if the Mac answered before
     */
    private void aMacWithInventory(DeviceInventoryKind kind, Optional<DeviceInventory> storedAnswer) {
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                .thenReturn(Optional.of(device));
        when(deviceInventoryRepository.findByDeviceIdAndOrganizationIdAndKind(deviceId, organizationId, kind))
                .thenReturn(storedAnswer);
    }

    /**
     * Purpose:
     * The inventory row the service saved.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the row passed to save
     */
    private DeviceInventory savedInventory() {
        ArgumentCaptor<DeviceInventory> saved = ArgumentCaptor.forClass(DeviceInventory.class);
        verify(deviceInventoryRepository).save(saved.capture());
        return saved.getValue();
    }

    /**
     * Purpose:
     * Queueing the inventory commands.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("queueInventory")
    class QueueInventory {

        // The Mac's current enrollment.
        private final DeviceEnrollment activeEnrollment = DeviceEnrollment.builder().id(UUID.randomUUID())
                .organizationId(organizationId).deviceId(deviceId).status(DeviceEnrollmentStatus.ACTIVE).build();

        /**
         * Purpose:
         * Arranges the locked Mac and its ACTIVE enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        private void aManagedMac() {
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(activeEnrollment));
        }

        /**
         * Purpose:
         * A Mac with nothing waiting gets every inventory command, in order, after the lock.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A Mac with nothing waiting gets DeviceInformation, SecurityInfo, InstalledApplicationList and "
                + "ProfileList, after the device lock")
        void nothingWaiting_queuesEveryCommandAfterLock() {
            // Arrange
            aManagedMac();

            // Act
            int queued = service.queueInventory(organizationId, deviceId);

            // Assert
            assertThat(queued).isEqualTo(4);
            InOrder order = inOrder(deviceRepository, deviceCommandRepository, deviceCommandService);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceCommandRepository).existsByEnrollmentIdAndRequestTypeAndStatusIn(
                    eq(activeEnrollment.getId()), eq(DeviceCommandRequestType.DEVICE_INFORMATION), any());
            order.verify(deviceCommandService).enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.DEVICE_INFORMATION, DeviceInventoryConstant.DEVICE_INFORMATION_COMMAND,
                    null, null, null);
            order.verify(deviceCommandService).enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.SECURITY_INFO, DeviceInventoryConstant.SECURITY_INFO_COMMAND, null, null,
                    null);
            order.verify(deviceCommandService).enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.INSTALLED_APPLICATION_LIST,
                    DeviceInventoryConstant.INSTALLED_APPLICATION_LIST_COMMAND, null, null, null);
            order.verify(deviceCommandService).enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.PROFILE_LIST, DeviceInventoryConstant.PROFILE_LIST_COMMAND, null, null,
                    null);
        }

        /**
         * Purpose:
         * A command still waiting is not queued again.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A kind of command still waiting for an offline Mac is not queued again")
        void waitingCommand_isNotQueuedAgain() {
            // Arrange: DeviceInformation still waits, SecurityInfo does not.
            aManagedMac();
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(eq(activeEnrollment.getId()),
                    eq(DeviceCommandRequestType.DEVICE_INFORMATION), any())).thenReturn(true);

            // Act
            int queued = service.queueInventory(organizationId, deviceId);

            // Assert
            assertThat(queued).isEqualTo(3);
            verify(deviceCommandService, never()).enqueueRequestedProfileCommand(any(), any(),
                    eq(DeviceCommandRequestType.DEVICE_INFORMATION), anyString(), any(), any(), any());
            verify(deviceCommandService).enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.SECURITY_INFO, DeviceInventoryConstant.SECURITY_INFO_COMMAND, null, null,
                    null);
        }

        /**
         * Purpose:
         * A deleted device is skipped, not refused.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device deleted since it was listed is skipped without an error")
        void deviceGone_isSkipped() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act
            int queued = service.queueInventory(organizationId, deviceId);

            // Assert
            assertThat(queued).isZero();
            verify(deviceEnrollmentRepository, never()).findByDeviceIdAndOrganizationIdAndStatus(any(), any(), any());
            verify(deviceCommandService, never()).enqueueRequestedProfileCommand(any(), any(), any(), anyString(),
                    any(), any(), any());
        }

        /**
         * Purpose:
         * A device out of management is skipped, not refused.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device without an ACTIVE enrollment by now is skipped without an error")
        void noActiveEnrollment_isSkipped() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());

            // Act
            int queued = service.queueInventory(organizationId, deviceId);

            // Assert
            assertThat(queued).isZero();
            verify(deviceCommandService, never()).enqueueRequestedProfileCommand(any(), any(), any(), anyString(),
                    any(), any(), any());
        }
    }

    /**
     * Purpose:
     * Queueing the inventory commands on an admin's request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("refreshInventory")
    class RefreshInventory {

        // The admin who asks.
        private final User admin = User.builder().id(UUID.randomUUID()).build();

        // The Mac's current enrollment.
        private final DeviceEnrollment activeEnrollment = DeviceEnrollment.builder().id(UUID.randomUUID())
                .organizationId(organizationId).deviceId(deviceId).status(DeviceEnrollmentStatus.ACTIVE).build();

        /**
         * Purpose:
         * Arranges the locked Mac and its ACTIVE enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        private void aManagedMac() {
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(activeEnrollment));
        }

        /**
         * Purpose:
         * Every inventory command is queued with the admin as requester and mapped as history rows.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A Mac with nothing waiting gets every inventory command, each naming the admin, after the "
                + "device lock")
        void nothingWaiting_queuesEveryCommandForAdmin() {
            // Arrange
            aManagedMac();
            List<DeviceCommand> queuedCommands = new ArrayList<>();
            for (DeviceCommandRequestType requestType : DeviceInventoryConstant.INVENTORY_REQUEST_TYPES) {
                DeviceCommand command = DeviceCommand.builder().id(UUID.randomUUID()).requestType(requestType)
                        .build();
                queuedCommands.add(command);
                when(deviceCommandService.enqueueRequestedProfileCommand(organizationId, deviceId, requestType,
                        DeviceInventoryConstant.INVENTORY_COMMANDS.get(requestType), null, admin.getId(), null))
                        .thenReturn(command);
            }
            List<DeviceCommandResponse> rows = List.of(DeviceCommandResponse.builder().build());
            when(deviceMapper.toCommandResponses(queuedCommands)).thenReturn(rows);

            // Act
            List<DeviceCommandResponse> response = service.refreshInventory(admin, organizationId, deviceId);

            // Assert
            assertThat(response).isSameAs(rows);
            InOrder order = inOrder(deviceRepository, deviceCommandService);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceCommandService).enqueueRequestedProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.DEVICE_INFORMATION, DeviceInventoryConstant.DEVICE_INFORMATION_COMMAND,
                    null, admin.getId(), null);
        }

        /**
         * Purpose:
         * A command still waiting is not queued again, so repeated clicks add nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A kind of command still waiting is not queued again on a refresh")
        void waitingCommand_isNotQueuedAgain() {
            // Arrange: every inventory command still waits.
            aManagedMac();
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(eq(activeEnrollment.getId()),
                    any(), any())).thenReturn(true);
            when(deviceMapper.toCommandResponses(List.of())).thenReturn(List.of());

            // Act
            List<DeviceCommandResponse> response = service.refreshInventory(admin, organizationId, deviceId);

            // Assert
            assertThat(response).isEmpty();
            verify(deviceCommandService, never()).enqueueRequestedProfileCommand(any(), any(), any(), anyString(),
                    any(), any(), any());
        }

        /**
         * Purpose:
         * A device of another organization, or a missing one, answers 404.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A device missing in the organization is refused with DEV_NOT_001 and nothing is queued")
        void unknownDevice_throwsNotFound() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.refreshInventory(admin, organizationId, deviceId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo("DEV_NOT_001");
            verify(deviceCommandService, never()).enqueueRequestedProfileCommand(any(), any(), any(), anyString(),
                    any(), any(), any());
        }

        /**
         * Purpose:
         * A device without an ACTIVE enrollment answers 409.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("A device without an ACTIVE enrollment is refused with DEV_STA_001 and nothing is queued")
        void noActiveEnrollment_throwsConflict() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(deviceId, organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.refreshInventory(admin, organizationId, deviceId))
                    .isInstanceOf(ConflictException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED.getCode());
            verify(deviceCommandService, never()).enqueueRequestedProfileCommand(any(), any(), any(), anyString(),
                    any(), any(), any());
        }
    }

    /**
     * Purpose:
     * Storing a DeviceInformation answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("recordDeviceInformation")
    class RecordDeviceInformation {

        /**
         * Purpose:
         * The reported details replace the stored ones and are kept with their read time.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The reported model, macOS version, build and name are stored with the time they were read")
        void reportedDetails_areStoredWithReadTime() {
            // Arrange: a Mac that never answered DeviceInformation.
            aMacWithInventory(DeviceInventoryKind.DEVICE_INFORMATION, Optional.empty());
            DeviceInformationReport report = new DeviceInformationReport(ENROLLED_SERIAL, "UDID-1", "Mac14,2",
                    "15.2", "24C101", "Ayse's MacBook");

            // Act
            service.recordDeviceInformation(organizationId, deviceId, report);

            // Assert: the device row and the inventory row both hold the answer, read now.
            assertThat(device.getModel()).isEqualTo("Mac14,2");
            assertThat(device.getOsVersion()).isEqualTo("15.2");
            assertThat(device.getOsBuild()).isEqualTo("24C101");
            assertThat(device.getName()).isEqualTo("Ayse's MacBook");
            assertThat(device.getUdid()).isEqualTo("UDID-1");
            DeviceInventory inventory = savedInventory();
            assertThat(inventory.getKind()).isEqualTo(DeviceInventoryKind.DEVICE_INFORMATION);
            assertThat(inventory.getOrganizationId()).isEqualTo(organizationId);
            assertThat(inventory.getCollectedAt()).isEqualTo(NOW);
            assertThat(inventory.getData()).containsEntry("SerialNumber", ENROLLED_SERIAL)
                    .containsEntry("Model", "Mac14,2").containsEntry("OSVersion", "15.2")
                    .containsEntry("BuildVersion", "24C101");
        }

        /**
         * Purpose:
         * A different reported serial never replaces the enrolled one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A different reported serial number is logged and the enrolled one kept")
        void otherSerial_keepsEnrolledSerial() {
            // Arrange
            aMacWithInventory(DeviceInventoryKind.DEVICE_INFORMATION, Optional.empty());
            DeviceInformationReport report = new DeviceInformationReport("C02OTHER0001", null, null, null, null,
                    null);

            // Act
            service.recordDeviceInformation(organizationId, deviceId, report);

            // Assert
            assertThat(device.getSerialNumber()).isEqualTo(ENROLLED_SERIAL);
            assertThat(savedInventory().getData()).containsEntry("SerialNumber", ENROLLED_SERIAL);
            verify(loggingService).warn(any(), any(), eq(DeviceInventoryServiceLogConstant.SERIAL_NUMBER_MISMATCH),
                    eq(deviceId));
        }

        /**
         * Purpose:
         * A value left out or longer than its column keeps the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A missing or overlong value keeps the stored one instead of failing the answer")
        void missingOrOverlongValues_keepStoredValues() {
            // Arrange
            aMacWithInventory(DeviceInventoryKind.DEVICE_INFORMATION, Optional.empty());
            DeviceInformationReport report = new DeviceInformationReport(null, null, "M".repeat(101), null,
                    "B".repeat(33), null);

            // Act
            service.recordDeviceInformation(organizationId, deviceId, report);

            // Assert
            assertThat(device.getModel()).isEqualTo("Mac13,1");
            assertThat(device.getOsBuild()).isEqualTo("23G80");
            assertThat(device.getOsVersion()).isEqualTo("14.6");
            assertThat(device.getName()).isEqualTo("Old name");
        }

        /**
         * Purpose:
         * A newer answer updates the device's row of the kind.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A newer answer replaces the stored row of its kind rather than adding one")
        void storedAnswer_isReplaced() {
            // Arrange
            DeviceInventory stored = DeviceInventory.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .deviceId(deviceId).kind(DeviceInventoryKind.DEVICE_INFORMATION)
                    .data(Map.of("Model", "Mac13,1")).collectedAt(Instant.parse("2026-12-19T10:00:00Z")).build();
            aMacWithInventory(DeviceInventoryKind.DEVICE_INFORMATION, Optional.of(stored));

            // Act
            service.recordDeviceInformation(organizationId, deviceId,
                    new DeviceInformationReport(null, null, "Mac14,2", null, null, null));

            // Assert
            DeviceInventory saved = savedInventory();
            assertThat(saved).isSameAs(stored);
            assertThat(saved.getCollectedAt()).isEqualTo(NOW);
            assertThat(saved.getData()).containsEntry("Model", "Mac14,2");
        }

        /**
         * Purpose:
         * A device of another organization stores nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device the organization does not have answers not found and stores nothing")
        void unknownDevice_throwsNotFound() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> service.recordDeviceInformation(organizationId, deviceId,
                    new DeviceInformationReport(null, null, "Mac14,2", null, null, null)))
                    .isInstanceOf(NotFoundException.class);
            verify(deviceInventoryRepository, never()).save(any());
        }
    }

    /**
     * Purpose:
     * Storing a SecurityInfo answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("recordSecurityInfo")
    class RecordSecurityInfo {

        /**
         * Purpose:
         * Only the allowlisted state is stored; secrets and unknown fields are dropped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Only the allowlisted FileVault, firewall and SIP state is stored, never a secret")
        void secretsAndUnknownFields_areDropped() {
            // Arrange: an answer with the state Kazan reads beside secrets and a field off the list.
            aMacWithInventory(DeviceInventoryKind.SECURITY_INFO, Optional.empty());
            Map<String, Object> fields = new HashMap<>();
            fields.put("FDE_Enabled", true);
            fields.put("FirewallSettings.FirewallEnabled", false);
            fields.put("SystemIntegrityProtectionEnabled", true);
            fields.put("FDE_PersonalRecoveryKeyCMS", REPORTED_CMS);
            fields.put("BootstrapToken", "bootstrap-token-that-must-never-be-stored");
            fields.put("FDE_HasPersonalRecoveryKey", true);

            // Act
            service.recordSecurityInfo(organizationId, deviceId, new DeviceSecurityReport(fields, REPORTED_CMS));

            // Assert
            DeviceInventory inventory = savedInventory();
            assertThat(inventory.getKind()).isEqualTo(DeviceInventoryKind.SECURITY_INFO);
            assertThat(inventory.getCollectedAt()).isEqualTo(NOW);
            assertThat(inventory.getData()).containsOnly(Map.entry("FDE_Enabled", true),
                    Map.entry("FirewallSettings.FirewallEnabled", false),
                    Map.entry("SystemIntegrityProtectionEnabled", true));
            assertThat(inventory.getData().toString()).doesNotContain(REPORTED_CMS);
        }

        /**
         * Purpose:
         * An allowlisted field of another shape or a long text is dropped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An allowlisted field holding a list or a long text is dropped")
        void nonScalarOrLongValues_areDropped() {
            // Arrange
            aMacWithInventory(DeviceInventoryKind.SECURITY_INFO, Optional.empty());
            Map<String, Object> fields = new HashMap<>();
            fields.put("FDE_Enabled", List.of(true));
            fields.put("SystemIntegrityProtectionEnabled", "x".repeat(256));

            // Act
            service.recordSecurityInfo(organizationId, deviceId, new DeviceSecurityReport(fields, null));

            // Assert
            assertThat(savedInventory().getData()).isEmpty();
        }

        /**
         * Purpose:
         * The recovery key goes to FileVault escrow after the device-row lock.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The recovery key the Mac sent is escrowed, after the device row is locked")
        void recoveryKey_isEscrowedAfterLock() {
            // Arrange
            aMacWithInventory(DeviceInventoryKind.SECURITY_INFO, Optional.empty());

            // Act
            service.recordSecurityInfo(organizationId, deviceId,
                    new DeviceSecurityReport(Map.of("FDE_Enabled", true), REPORTED_CMS));

            // Assert
            InOrder order = inOrder(deviceRepository, deviceFileVaultKeyService);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceFileVaultKeyService).escrow(organizationId, deviceId, REPORTED_CMS);
        }

        /**
         * Purpose:
         * A Mac without a recovery key escrows nothing.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An answer without a recovery key escrows nothing")
        void noRecoveryKey_escrowsNothing() {
            // Arrange
            aMacWithInventory(DeviceInventoryKind.SECURITY_INFO, Optional.empty());

            // Act
            service.recordSecurityInfo(organizationId, deviceId,
                    new DeviceSecurityReport(Map.of("FDE_Enabled", false), "  "));

            // Assert
            verify(deviceFileVaultKeyService, never()).escrow(any(), any(), anyString());
        }

        /**
         * Purpose:
         * The report's text form never carries the recovery key.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("The report printed to a log never shows the recovery key")
        void reportText_leavesOutRecoveryKey() {
            // Arrange
            DeviceSecurityReport report = new DeviceSecurityReport(Map.of("FDE_Enabled", true), REPORTED_CMS);

            // Act
            String text = report.toString();

            // Assert
            assertThat(text).doesNotContain(REPORTED_CMS).contains("recoveryKeySent=true");
        }
    }

    /**
     * Purpose:
     * Storing an InstalledApplicationList answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("recordInstalledApplications")
    class RecordInstalledApplications {

        /**
         * Purpose:
         * The rows the service saved.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         * @return the rows passed to saveAll
         */
        @SuppressWarnings("unchecked")
        private List<DeviceInstalledApp> savedApps() {
            ArgumentCaptor<List<DeviceInstalledApp>> saved = ArgumentCaptor.forClass(List.class);
            verify(deviceInstalledAppRepository).saveAll(saved.capture());
            return saved.getValue();
        }

        @Test
        @DisplayName("The listed apps replace the stored ones after the device lock, with the read time")
        void listedApps_replaceStoredAppsAfterLock() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            List<DeviceInstalledAppReport> apps = List.of(
                    new DeviceInstalledAppReport("com.apple.Safari", "Safari", "18.2"),
                    new DeviceInstalledAppReport(null, "Legacy Tool", null));

            // Act
            service.recordInstalledApplications(organizationId, deviceId, apps);

            // Assert
            InOrder order = inOrder(deviceRepository, deviceInstalledAppRepository);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceInstalledAppRepository).deleteByDeviceIdAndOrganizationId(deviceId, organizationId);
            List<DeviceInstalledApp> saved = savedApps();
            assertThat(saved).extracting(DeviceInstalledApp::getName).containsExactly("Safari", "Legacy Tool");
            assertThat(saved.get(0).getBundleId()).isEqualTo("com.apple.Safari");
            assertThat(saved.get(0).getVersion()).isEqualTo("18.2");
            assertThat(saved.get(1).getBundleId()).isNull();
            assertThat(saved).allSatisfy(app -> {
                assertThat(app.getOrganizationId()).isEqualTo(organizationId);
                assertThat(app.getDeviceId()).isEqualTo(deviceId);
                assertThat(app.getCollectedAt()).isEqualTo(NOW);
            });
        }

        @Test
        @DisplayName("An app with a value longer than its column is left out, the rest are stored")
        void overlongValue_leavesAppOut() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            String longName = "n".repeat(DeviceInventoryConstant.APP_NAME_MAX_LENGTH + 1);
            String longBundleId = "b".repeat(DeviceInventoryConstant.APP_BUNDLE_ID_MAX_LENGTH + 1);
            String longVersion = "1".repeat(DeviceInventoryConstant.APP_VERSION_MAX_LENGTH + 1);
            List<DeviceInstalledAppReport> apps = List.of(
                    new DeviceInstalledAppReport("com.example.name", longName, "1.0"),
                    new DeviceInstalledAppReport(longBundleId, "Long Bundle", "1.0"),
                    new DeviceInstalledAppReport("com.example.version", "Long Version", longVersion),
                    new DeviceInstalledAppReport("com.example.fits", "Fits", "1.0"));

            // Act
            service.recordInstalledApplications(organizationId, deviceId, apps);

            // Assert
            assertThat(savedApps()).extracting(DeviceInstalledApp::getName).containsExactly("Fits");
        }

        @Test
        @DisplayName("Only the first apps up to the cap are stored")
        void moreAppsThanCap_storesUpToCap() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.of(device));
            List<DeviceInstalledAppReport> apps = new ArrayList<>();
            for (int index = 0; index <= DeviceInventoryConstant.INSTALLED_APPS_MAX_COUNT; index++) {
                apps.add(new DeviceInstalledAppReport(null, "App " + index, null));
            }

            // Act
            service.recordInstalledApplications(organizationId, deviceId, apps);

            // Assert
            assertThat(savedApps()).hasSize(DeviceInventoryConstant.INSTALLED_APPS_MAX_COUNT);
        }

        @Test
        @DisplayName("A device of another organization is refused and nothing is removed")
        void unknownDevice_throwsNotFound() {
            // Arrange
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());
            List<DeviceInstalledAppReport> apps = List.of(new DeviceInstalledAppReport(null, "Safari", null));

            // Act and Assert
            assertThatThrownBy(() -> service.recordInstalledApplications(organizationId, deviceId, apps))
                    .isInstanceOf(NotFoundException.class);
            verify(deviceInstalledAppRepository, never()).deleteByDeviceIdAndOrganizationId(any(), any());
        }
    }

    /**
     * Purpose:
     * Storing a ProfileList answer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Storing the profiles a Mac listed")
    class RecordProfileList {

        @Test
        @DisplayName("The listed identifiers replace the stored answer after the device lock, with the read time")
        void listedProfiles_replaceStoredAnswerAfterLock() {
            // Arrange: the Mac answered a ProfileList before.
            DeviceInventory storedAnswer = DeviceInventory.builder().organizationId(organizationId).deviceId(deviceId)
                    .kind(DeviceInventoryKind.PROFILE_LIST)
                    .data(Map.of(DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS, List.of("com.example.old")))
                    .collectedAt(NOW.minusSeconds(86400)).build();
            aMacWithInventory(DeviceInventoryKind.PROFILE_LIST, Optional.of(storedAnswer));

            // Act: the Mac now lists two profiles.
            service.recordProfileList(organizationId, deviceId, List.of("com.example.firewall", "com.example.passcode"));

            // Assert: the stored row holds only the new identifiers, in the Mac's order, read now.
            InOrder order = inOrder(deviceRepository, deviceInventoryRepository);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(deviceId, organizationId);
            order.verify(deviceInventoryRepository).save(storedAnswer);
            assertThat(savedInventory().getData()).containsExactly(Map.entry(
                    DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS,
                    List.of("com.example.firewall", "com.example.passcode")));
            assertThat(savedInventory().getCollectedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("A first answer starts the device's PROFILE_LIST row in its organization")
        void firstAnswer_startsTheRow() {
            // Arrange: the Mac never answered a ProfileList.
            aMacWithInventory(DeviceInventoryKind.PROFILE_LIST, Optional.empty());

            // Act: the Mac lists one profile.
            service.recordProfileList(organizationId, deviceId, List.of("com.example.firewall"));

            // Assert: a new row of the device and kind is stored.
            DeviceInventory saved = savedInventory();
            assertThat(saved.getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getDeviceId()).isEqualTo(deviceId);
            assertThat(saved.getKind()).isEqualTo(DeviceInventoryKind.PROFILE_LIST);
        }

        @Test
        @DisplayName("An identifier longer than a profile identifier is left out, and a repeated one is kept once")
        void overlongOrRepeatedIdentifier_isKeptOnlyWhenItFits() {
            // Arrange: the answer repeats one identifier and holds one too long for the column.
            aMacWithInventory(DeviceInventoryKind.PROFILE_LIST, Optional.empty());
            String overlongIdentifier = "p".repeat(DeviceInventoryConstant.PROFILE_IDENTIFIER_MAX_LENGTH + 1);

            // Act: the Mac's answer is stored.
            service.recordProfileList(organizationId, deviceId,
                    List.of("com.example.firewall", overlongIdentifier, "com.example.firewall"));

            // Assert: only the fitting identifier is kept, once.
            assertThat(savedInventory().getData().get(DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS))
                    .isEqualTo(List.of("com.example.firewall"));
        }

        @Test
        @DisplayName("Only the first identifiers up to the cap are stored")
        void moreProfilesThanCap_storesUpToCap() {
            // Arrange: the answer lists one profile more than the cap.
            aMacWithInventory(DeviceInventoryKind.PROFILE_LIST, Optional.empty());
            List<String> listedProfiles = new ArrayList<>();
            for (int index = 0; index <= DeviceInventoryConstant.PROFILES_MAX_COUNT; index++) {
                listedProfiles.add("com.example.profile" + index);
            }

            // Act: the Mac's answer is stored.
            service.recordProfileList(organizationId, deviceId, listedProfiles);

            // Assert: the identifiers past the cap are left out.
            assertThat((List<?>) savedInventory().getData().get(DeviceInventoryConstant.FIELD_PROFILE_IDENTIFIERS))
                    .hasSize(DeviceInventoryConstant.PROFILES_MAX_COUNT);
        }

        @Test
        @DisplayName("A device of another organization is refused and nothing is stored")
        void unknownDevice_throwsNotFound() {
            // Arrange: the organization has no such device.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());
            List<String> listedProfiles = List.of("com.example.firewall");

            // Act and Assert: the answer is refused and no row is written.
            assertThatThrownBy(() -> service.recordProfileList(organizationId, deviceId, listedProfiles))
                    .isInstanceOf(NotFoundException.class);
            verify(deviceInventoryRepository, never()).save(any());
        }
    }

    /**
     * Purpose:
     * Recording the update state a Mac reports in its status report.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Recording a Mac's macOS update state")
    class RecordSoftwareUpdateState {

        @Test
        @DisplayName("A Mac's first report is stored as its update inventory with the time it was read")
        void firstReport_isStored() {
            // Arrange: the Mac has no update inventory yet and reports its install state and version.
            aMacWithInventory(DeviceInventoryKind.SOFTWARE_UPDATE, Optional.empty());
            Map<String, Object> reportedState = Map.of("softwareupdate.install-state", "downloading",
                    "device.operating-system.version", "14.6");

            // Act: the report is recorded.
            service.recordSoftwareUpdateState(organizationId, deviceId, reportedState);

            // Assert: a new row of the device holds exactly the reported values.
            DeviceInventory inventory = savedInventory();
            assertThat(inventory.getKind()).isEqualTo(DeviceInventoryKind.SOFTWARE_UPDATE);
            assertThat(inventory.getOrganizationId()).isEqualTo(organizationId);
            assertThat(inventory.getDeviceId()).isEqualTo(deviceId);
            assertThat(inventory.getCollectedAt()).isEqualTo(NOW);
            assertThat(inventory.getData()).isEqualTo(reportedState);
        }

        @Test
        @DisplayName("A later report replaces the values it names, removes the ones it reports gone and keeps the rest")
        void laterReport_updatesOnlyWhatItNames() {
            // Arrange: the stored state has a pending version; the Mac now reports the install done.
            Map<String, Object> storedState = new HashMap<>();
            storedState.put("softwareupdate.install-state", "downloading");
            storedState.put("softwareupdate.pending-version.os-version", "15.2");
            storedState.put("device.operating-system.version", "14.6");
            DeviceInventory stored = DeviceInventory.builder().organizationId(organizationId).deviceId(deviceId)
                    .kind(DeviceInventoryKind.SOFTWARE_UPDATE).data(storedState).collectedAt(NOW).build();
            aMacWithInventory(DeviceInventoryKind.SOFTWARE_UPDATE, Optional.of(stored));
            Map<String, Object> reportedState = new HashMap<>();
            reportedState.put("softwareupdate.install-state", "none");
            reportedState.put("softwareupdate.pending-version.os-version", null);

            // Act: the report is recorded.
            service.recordSoftwareUpdateState(organizationId, deviceId, reportedState);

            // Assert: the stored row is updated; the running version it did not name stays.
            DeviceInventory inventory = savedInventory();
            assertThat(inventory).isSameAs(stored);
            assertThat(inventory.getData()).containsOnly(Map.entry("softwareupdate.install-state", "none"),
                    Map.entry("device.operating-system.version", "14.6"));
        }

        @Test
        @DisplayName("A device of another organization is refused and nothing is stored")
        void unknownDevice_throwsNotFound() {
            // Arrange: the organization has no device with the ID.
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(deviceId, organizationId))
                    .thenReturn(Optional.empty());
            Map<String, Object> reportedState = Map.of("softwareupdate.install-state", "none");

            // Act and Assert: the refusal reaches the caller and no row is written.
            assertThatThrownBy(() -> service.recordSoftwareUpdateState(organizationId, deviceId, reportedState))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo("DEV_NOT_001");
            verify(deviceInventoryRepository, never()).save(any());
        }
    }
}
