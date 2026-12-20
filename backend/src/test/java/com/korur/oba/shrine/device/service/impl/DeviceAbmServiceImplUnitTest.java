package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.repository.DeviceRepository;

/**
 * Purpose:
 * Pins how the Apple Business list and the profile outcomes are written to the devices.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing the Apple Business state of devices")
class DeviceAbmServiceImplUnitTest {

    private static final String SERIAL = "C02TESTSER01";
    private static final Instant ASSIGNED = Instant.parse("2026-12-01T09:00:00Z");
    private static final Instant REMOVED = Instant.parse("2026-12-05T09:00:00Z");
    private static final Instant LISTED = Instant.parse("2026-12-03T09:00:00Z");

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceAbmServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceAbmServiceImpl(deviceRepository, loggingService);
    }

    private Device aStoredDevice() {
        return Device.builder().id(UUID.randomUUID()).organizationId(organizationId).serialNumber(SERIAL)
                .status(DeviceStatus.ENROLLED).build();
    }

    private Device captureSaved() {
        ArgumentCaptor<Device> saved = ArgumentCaptor.forClass(Device.class);
        verify(deviceRepository).save(saved.capture());
        return saved.getValue();
    }

    @Nested
    @DisplayName("applyAbmEntry")
    class ApplyAbmEntry {

        @Test
        @DisplayName("A newly listed Mac becomes a PENDING device of the organization")
        void newMac_becomesPendingDevice() {
            // Arrange: no device has the serial.
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.empty());

            // Act: apply the listed Mac.
            service.applyAbmEntry(organizationId, new DeviceAbmEntry(SERIAL, ASSIGNED, null, null, LISTED));

            // Assert: a PENDING device, listed since its assignment.
            Device saved = captureSaved();
            assertThat(saved.getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getSerialNumber()).isEqualTo(SERIAL);
            assertThat(saved.getStatus()).isEqualTo(DeviceStatus.PENDING);
            assertThat(saved.getAbmAssignedAt()).isEqualTo(ASSIGNED);
            assertThat(saved.getAbmListedAt()).isEqualTo(LISTED);
            assertThat(saved.getAbmRemovedAt()).isNull();
        }

        @Test
        @DisplayName("A removed Mac keeps its device and its status, marked removed")
        void removedMac_isMarkedRemoved() {
            // Arrange: the Mac is enrolled and was listed.
            Device device = aStoredDevice();
            device.setAbmAssignedAt(ASSIGNED);
            device.setAbmListedAt(LISTED);
            device.setAbmProfileUuid("profile-1");
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.of(device));

            // Act: Apple Business removed it.
            service.applyAbmEntry(organizationId, new DeviceAbmEntry(SERIAL, ASSIGNED, REMOVED, null, null));

            // Assert: still enrolled, the assignment and the last listing kept, removed since the change.
            Device saved = captureSaved();
            assertThat(saved.getStatus()).isEqualTo(DeviceStatus.ENROLLED);
            assertThat(saved.getAbmAssignedAt()).isEqualTo(ASSIGNED);
            assertThat(saved.getAbmListedAt()).isEqualTo(LISTED);
            assertThat(saved.getAbmRemovedAt()).isEqualTo(REMOVED);
        }

        @Test
        @DisplayName("A Mac listed again clears its removal and an earlier failed assignment")
        void relistedMac_clearsRemovalAndFailure() {
            // Arrange: the Mac was removed and its last assignment failed.
            Device device = aStoredDevice();
            device.setAbmRemovedAt(REMOVED);
            device.setAbmProfileError("APL_UPS_008");
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.of(device));

            // Act: Apple lists it again with a profile.
            service.applyAbmEntry(organizationId, new DeviceAbmEntry(SERIAL, ASSIGNED, null, "profile-1", LISTED));

            // Assert: listed, with the profile and no error.
            Device saved = captureSaved();
            assertThat(saved.getAbmRemovedAt()).isNull();
            assertThat(saved.getAbmProfileUuid()).isEqualTo("profile-1");
            assertThat(saved.getAbmProfileError()).isNull();
        }

        @Test
        @DisplayName("A Mac removed before Ulak stored it gets no device")
        void unknownRemovedMac_isNotStored() {
            // Arrange: no device has the serial.
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.empty());

            // Act: apply the removal.
            service.applyAbmEntry(organizationId, new DeviceAbmEntry(SERIAL, ASSIGNED, REMOVED, null, null));

            // Assert: nothing is written.
            verify(deviceRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("recordProfileOutcome")
    class RecordProfileOutcome {

        @Test
        @DisplayName("A success stores the profile and clears an earlier failure")
        void success_storesProfile() {
            // Arrange: the Mac failed before.
            Device device = aStoredDevice();
            device.setAbmProfileError("APL_UPS_008");
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.of(device));

            // Act: Apple assigned the profile.
            service.recordProfileOutcome(organizationId, SERIAL, "profile-1", null);

            // Assert: the profile, no error.
            Device saved = captureSaved();
            assertThat(saved.getAbmProfileUuid()).isEqualTo("profile-1");
            assertThat(saved.getAbmProfileError()).isNull();
        }

        @Test
        @DisplayName("A failure shows its code and keeps the profile the Mac had")
        void failure_storesCode() {
            // Arrange: the Mac has another profile.
            Device device = aStoredDevice();
            device.setAbmProfileUuid("another-profile");
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.of(device));

            // Act: Apple refused the assignment.
            service.recordProfileOutcome(organizationId, SERIAL, "profile-1", "APL_UPS_008");

            // Assert: the code, the old profile.
            Device saved = captureSaved();
            assertThat(saved.getAbmProfileUuid()).isEqualTo("another-profile");
            assertThat(saved.getAbmProfileError()).isEqualTo("APL_UPS_008");
        }

        @Test
        @DisplayName("A Mac deleted meanwhile has nothing to record")
        void deletedMac_isSkipped() {
            // Arrange: the device is gone.
            when(deviceRepository.findByOrganizationIdAndSerialNumberForUpdate(organizationId, SERIAL))
                    .thenReturn(Optional.empty());

            // Act: record the outcome.
            service.recordProfileOutcome(organizationId, SERIAL, "profile-1", null);

            // Assert: nothing is written.
            verify(deviceRepository, never()).save(any());
        }
    }
}
