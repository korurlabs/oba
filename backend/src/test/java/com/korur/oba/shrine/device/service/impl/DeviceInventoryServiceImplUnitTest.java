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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceInventoryServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceInventoryRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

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
 * @updated 2026-12-20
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

    // Not read here; the validator needs it.
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    // Holds the inventory rows.
    @Mock
    private DeviceInventoryRepository deviceInventoryRepository;

    // Takes the recovery key.
    @Mock
    private DeviceFileVaultKeyService deviceFileVaultKeyService;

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
                loggingService);
        service = new DeviceInventoryServiceImpl(deviceInventoryRepository, deviceValidator,
                deviceFileVaultKeyService, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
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
}
