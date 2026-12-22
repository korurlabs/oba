package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.helper.DeviceActionCommandBuilder;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineProfileService;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.service.DeviceUpdateDeclarationService;

/**
 * Purpose:
 * Pins how a changed baseline reaches the Macs: only changed profiles are installed, only on ACTIVE
 * enrollments, each Mac under its device lock in device order, a waiting older command is cancelled first, each
 * Mac gets one push however many commands it got, and a Mac retired meanwhile is skipped.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Delivering a changed device baseline to the Macs")
class DeviceBaselineDeliveryServiceImplUnitTest {

    private static final String FIREWALL_IDENTIFIER = "com.korur.ulak.baseline.firewall";
    private static final String PASSCODE_IDENTIFIER = "com.korur.ulak.baseline.passcode";
    private static final String FILEVAULT_IDENTIFIER = "com.korur.ulak.baseline.filevault";
    private static final String FILEVAULT_ESCROW_IDENTIFIER = "com.korur.ulak.baseline.filevault-escrow";
    private static final String DECLARATIVE_MANAGEMENT_PLIST = "<plist>DeclarativeManagement</plist>";

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;

    @Mock
    private DeviceProfileRepository deviceProfileRepository;

    @Mock
    private DeviceCommandRepository deviceCommandRepository;

    @Mock
    private DeviceBaselineProfileService deviceBaselineProfileService;

    @Mock
    private DeviceUpdateDeclarationService deviceUpdateDeclarationService;

    @Mock
    private DeviceProfileService deviceProfileService;

    @Mock
    private DeviceCommandService deviceCommandService;

    @Mock
    private DeviceActionCommandBuilder deviceActionCommandBuilder;

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineDeliveryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceBaselineDeliveryServiceImpl(deviceEnrollmentRepository, deviceProfileRepository,
                deviceCommandRepository, deviceBaselineProfileService, deviceUpdateDeclarationService,
                deviceProfileService, deviceCommandService, deviceActionCommandBuilder, deviceRepository,
                loggingService);
    }

    private DeviceEnrollment anActiveEnrollment(UUID deviceId) {
        return DeviceEnrollment.builder().id(UUID.randomUUID()).organizationId(organizationId).deviceId(deviceId)
                .status(DeviceEnrollmentStatus.ACTIVE).build();
    }

    private DeviceProfile aProfile(String identifier, int version) {
        return DeviceProfile.builder().id(UUID.randomUUID()).organizationId(organizationId).identifier(identifier)
                .version(version).build();
    }

    // The organization's Macs, listed in device order, still live and ACTIVE when each is re-read under its lock.
    private void macsWithActiveEnrollments(DeviceEnrollment... enrollments) {
        when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of(enrollments));
        for (DeviceEnrollment enrollment : enrollments) {
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(enrollment.getDeviceId(), organizationId))
                    .thenReturn(Optional.of(Device.builder().id(enrollment.getDeviceId()).build()));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(enrollment.getDeviceId(),
                    organizationId, DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(enrollment));
        }
    }

    // The stored profile versions before the change; a null version means the profile was never stored. The
    // FileVault profiles stay at version 1, as the saves in these tests return only the firewall and passcode ones.
    private void storedVersions(Integer firewallVersion, Integer passcodeVersion) {
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FIREWALL_IDENTIFIER))
                .thenReturn(storedProfile(FIREWALL_IDENTIFIER, firewallVersion));
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, PASSCODE_IDENTIFIER))
                .thenReturn(storedProfile(PASSCODE_IDENTIFIER, passcodeVersion));
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FILEVAULT_IDENTIFIER))
                .thenReturn(storedProfile(FILEVAULT_IDENTIFIER, 1));
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FILEVAULT_ESCROW_IDENTIFIER))
                .thenReturn(storedProfile(FILEVAULT_ESCROW_IDENTIFIER, 1));
    }

    private Optional<DeviceProfile> storedProfile(String identifier, Integer version) {
        if (version == null) {
            return Optional.empty();
        }
        return Optional.of(aProfile(identifier, version));
    }

    @Nested
    @DisplayName("deliverBaseline")
    class DeliverBaseline {

        @Test
        @DisplayName("Without an ACTIVE enrollment nothing is regenerated or queued")
        void noActiveEnrollment_regeneratesNothing() {
            // Arrange: the organization manages no Mac.
            when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of());

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert: no profile is signed, so an organization without Apple can still change its baseline.
            assertThat(queued).isZero();
            verifyNoInteractions(deviceBaselineProfileService, deviceUpdateDeclarationService, deviceProfileService,
                    deviceCommandService, deviceRepository);
        }

        @Test
        @DisplayName("First profiles and changed declarations queue two installs and one sync per Mac")
        void everythingNew_queuesEveryPayloadOnEveryMac() {
            // Arrange: two Macs, no stored profile yet, and the declarations changed.
            DeviceEnrollment first = anActiveEnrollment(UUID.randomUUID());
            DeviceEnrollment second = anActiveEnrollment(UUID.randomUUID());
            macsWithActiveEnrollments(first, second);
            storedVersions(null, null);
            DeviceProfile firewall = aProfile(FIREWALL_IDENTIFIER, 1);
            DeviceProfile passcode = aProfile(PASSCODE_IDENTIFIER, 1);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(firewall, passcode));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(true);
            when(deviceActionCommandBuilder.buildDeclarativeManagement()).thenReturn(DECLARATIVE_MANAGEMENT_PLIST);

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert: each Mac gets both profiles and one DeclarativeManagement, all woken by a single push.
            assertThat(queued).isEqualTo(6);
            for (DeviceEnrollment enrollment : List.of(first, second)) {
                verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                        firewall.getId(), false);
                verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                        passcode.getId(), false);
                verify(deviceCommandService).enqueueProfileCommand(organizationId, enrollment.getDeviceId(),
                        DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST, null, false);
                verify(deviceCommandService, times(1)).requestPush(organizationId, enrollment.getId());
            }
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), eq(true));
        }

        @Test
        @DisplayName("Only the profile whose version rose is installed; unchanged declarations queue no sync")
        void onlyPasscodeChanged_installsOnlyThePasscodeProfile() {
            // Arrange: the firewall profile keeps version 3, the passcode profile goes from 2 to 3.
            DeviceEnrollment enrollment = anActiveEnrollment(UUID.randomUUID());
            macsWithActiveEnrollments(enrollment);
            storedVersions(3, 2);
            DeviceProfile firewall = aProfile(FIREWALL_IDENTIFIER, 3);
            DeviceProfile passcode = aProfile(PASSCODE_IDENTIFIER, 3);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(firewall, passcode));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(false);

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert: one install of the passcode profile, no DeclarativeManagement, and one push.
            assertThat(queued).isEqualTo(1);
            verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                    passcode.getId(), false);
            verify(deviceProfileService, never()).installProfile(organizationId, enrollment.getDeviceId(),
                    firewall.getId(), false);
            verify(deviceCommandService, never()).enqueueProfileCommand(any(), any(), any(), any(), any(), eq(false));
            verify(deviceCommandService).requestPush(organizationId, enrollment.getId());
        }

        @Test
        @DisplayName("A change that alters no payload locks no Mac and queues nothing")
        void noPayloadChanged_queuesNothing() {
            // Arrange: both profiles keep their versions and the declarations stay.
            DeviceEnrollment enrollment = anActiveEnrollment(UUID.randomUUID());
            when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of(enrollment));
            storedVersions(4, 4);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(aProfile(FIREWALL_IDENTIFIER, 4), aProfile(PASSCODE_IDENTIFIER, 4)));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(false);

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert
            assertThat(queued).isZero();
            verifyNoInteractions(deviceRepository, deviceProfileService, deviceCommandService,
                    deviceCommandRepository);
        }

        @Test
        @DisplayName("Each Mac is locked before its waiting older commands are cancelled and the new ones queued")
        void eachMac_isLockedThenCancelledThenQueued() {
            // Arrange: one Mac, a new passcode version and changed declarations.
            DeviceEnrollment enrollment = anActiveEnrollment(UUID.randomUUID());
            macsWithActiveEnrollments(enrollment);
            storedVersions(1, 1);
            DeviceProfile passcode = aProfile(PASSCODE_IDENTIFIER, 2);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(aProfile(FIREWALL_IDENTIFIER, 1), passcode));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(true);
            when(deviceActionCommandBuilder.buildDeclarativeManagement()).thenReturn(DECLARATIVE_MANAGEMENT_PLIST);

            // Act
            service.deliverBaseline(organizationId);

            // Assert: lock, cancel the waiting install, install, cancel the waiting sync, sync, then one push.
            InOrder order = inOrder(deviceRepository, deviceCommandRepository, deviceProfileService,
                    deviceCommandService);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(enrollment.getDeviceId(), organizationId);
            order.verify(deviceCommandRepository).cancelWaitingProfileCommands(eq(enrollment.getId()),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), eq(PASSCODE_IDENTIFIER),
                    eq(List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.NOT_NOW)),
                    eq(DeviceCommandStatus.CANCELED), any());
            order.verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                    passcode.getId(), false);
            order.verify(deviceCommandRepository).cancelWaitingCommands(eq(enrollment.getId()),
                    eq(DeviceCommandRequestType.DECLARATIVE_MANAGEMENT),
                    eq(List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.NOT_NOW)),
                    eq(DeviceCommandStatus.CANCELED), any());
            order.verify(deviceCommandService).enqueueProfileCommand(organizationId, enrollment.getDeviceId(),
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST, null, false);
            order.verify(deviceCommandService).requestPush(organizationId, enrollment.getId());
        }

        @Test
        @DisplayName("The Macs are locked in the device order the enrollments were listed in")
        void macs_areLockedInDeviceOrder() {
            // Arrange: two Macs listed in device order, one new profile.
            DeviceEnrollment first = anActiveEnrollment(UUID.randomUUID());
            DeviceEnrollment second = anActiveEnrollment(UUID.randomUUID());
            macsWithActiveEnrollments(first, second);
            storedVersions(1, 1);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(aProfile(FIREWALL_IDENTIFIER, 2), aProfile(PASSCODE_IDENTIFIER, 1)));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(false);

            // Act
            service.deliverBaseline(organizationId);

            // Assert
            InOrder order = inOrder(deviceRepository);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(first.getDeviceId(), organizationId);
            order.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(second.getDeviceId(), organizationId);
        }

        @Test
        @DisplayName("A Mac whose enrollment ended before its lock was taken is skipped, not failed")
        void endedEnrollment_isSkipped() {
            // Arrange: the Mac was retired between the listing and its lock.
            DeviceEnrollment enrollment = anActiveEnrollment(UUID.randomUUID());
            when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of(enrollment));
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(enrollment.getDeviceId(), organizationId))
                    .thenReturn(Optional.of(Device.builder().id(enrollment.getDeviceId()).build()));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(enrollment.getDeviceId(),
                    organizationId, DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());
            storedVersions(null, null);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(aProfile(FIREWALL_IDENTIFIER, 1), aProfile(PASSCODE_IDENTIFIER, 1)));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(true);

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert: nothing is queued or pushed for the Mac.
            assertThat(queued).isZero();
            verifyNoInteractions(deviceProfileService, deviceCommandService);
        }

        @Test
        @DisplayName("A Mac retired before its lock was taken is skipped, and the next Mac still gets its commands")
        void retiredMac_isSkippedAndTheNextMacIsServed() {
            // Arrange: the first Mac was retired (soft-deleted) between the listing and its lock.
            DeviceEnrollment retired = anActiveEnrollment(UUID.randomUUID());
            DeviceEnrollment managed = anActiveEnrollment(UUID.randomUUID());
            when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of(retired, managed));
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(retired.getDeviceId(), organizationId))
                    .thenReturn(Optional.empty());
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(managed.getDeviceId(), organizationId))
                    .thenReturn(Optional.of(Device.builder().id(managed.getDeviceId()).build()));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(managed.getDeviceId(),
                    organizationId, DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(managed));
            storedVersions(1, 1);
            DeviceProfile firewall = aProfile(FIREWALL_IDENTIFIER, 2);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(firewall, aProfile(PASSCODE_IDENTIFIER, 1)));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(false);

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert: the retired Mac gets no command and no push, so the change does not fail; the other is served.
            assertThat(queued).isEqualTo(1);
            verify(deviceProfileService, never()).installProfile(eq(organizationId),
                    eq(retired.getDeviceId()), any(), anyBoolean());
            verify(deviceCommandService, never()).requestPush(organizationId, retired.getId());
            verify(deviceProfileService).installProfile(organizationId, managed.getDeviceId(),
                    firewall.getId(), false);
            verify(deviceCommandService).requestPush(organizationId, managed.getId());
        }
    }
}
