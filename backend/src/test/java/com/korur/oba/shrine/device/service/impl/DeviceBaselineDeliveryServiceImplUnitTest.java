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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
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
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceBaselineProfileService;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.service.DeviceUpdateDeclarationService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

/**
 * Purpose:
 * Pins how a changed baseline reaches the Macs: only changed profiles are installed, only on ACTIVE
 * enrollments, each Mac under its device lock in device order, and a waiting older command is cancelled first.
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
    private DeviceValidator deviceValidator;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineDeliveryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceBaselineDeliveryServiceImpl(deviceEnrollmentRepository, deviceProfileRepository,
                deviceCommandRepository, deviceBaselineProfileService, deviceUpdateDeclarationService,
                deviceProfileService, deviceCommandService, deviceActionCommandBuilder, deviceValidator,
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

    // The organization's Macs, listed in device order and still ACTIVE when each is re-read under its lock.
    private void macsWithActiveEnrollments(DeviceEnrollment... enrollments) {
        when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of(enrollments));
        for (DeviceEnrollment enrollment : enrollments) {
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(enrollment.getDeviceId(),
                    organizationId, DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.of(enrollment));
        }
    }

    // The stored profile versions before the change; a null version means the profile was never stored.
    private void storedVersions(Integer firewallVersion, Integer passcodeVersion) {
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FIREWALL_IDENTIFIER))
                .thenReturn(storedProfile(FIREWALL_IDENTIFIER, firewallVersion));
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, PASSCODE_IDENTIFIER))
                .thenReturn(storedProfile(PASSCODE_IDENTIFIER, passcodeVersion));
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
                    deviceCommandService, deviceValidator);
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

            // Assert: each Mac gets both profiles and one DeclarativeManagement.
            assertThat(queued).isEqualTo(6);
            for (DeviceEnrollment enrollment : List.of(first, second)) {
                verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                        firewall.getId());
                verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                        passcode.getId());
                verify(deviceCommandService).enqueue(organizationId, enrollment.getDeviceId(),
                        DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST);
            }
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

            // Assert: one install of the passcode profile and no DeclarativeManagement.
            assertThat(queued).isEqualTo(1);
            verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(), passcode.getId());
            verify(deviceProfileService, never()).installProfile(organizationId, enrollment.getDeviceId(),
                    firewall.getId());
            verifyNoInteractions(deviceCommandService);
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
            verifyNoInteractions(deviceValidator, deviceProfileService, deviceCommandService,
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

            // Assert: lock, cancel the waiting install, install, cancel the waiting sync, sync.
            InOrder order = inOrder(deviceValidator, deviceCommandRepository, deviceProfileService,
                    deviceCommandService);
            order.verify(deviceValidator).ensureDeviceExistsForUpdate(organizationId, enrollment.getDeviceId());
            order.verify(deviceCommandRepository).cancelWaitingProfileCommands(eq(enrollment.getId()),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), eq(PASSCODE_IDENTIFIER),
                    eq(List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.NOT_NOW)),
                    eq(DeviceCommandStatus.CANCELED), any());
            order.verify(deviceProfileService).installProfile(organizationId, enrollment.getDeviceId(),
                    passcode.getId());
            order.verify(deviceCommandRepository).cancelWaitingCommands(eq(enrollment.getId()),
                    eq(DeviceCommandRequestType.DECLARATIVE_MANAGEMENT),
                    eq(List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.NOT_NOW)),
                    eq(DeviceCommandStatus.CANCELED), any());
            order.verify(deviceCommandService).enqueue(organizationId, enrollment.getDeviceId(),
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST);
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
            InOrder order = inOrder(deviceValidator);
            order.verify(deviceValidator).ensureDeviceExistsForUpdate(organizationId, first.getDeviceId());
            order.verify(deviceValidator).ensureDeviceExistsForUpdate(organizationId, second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac whose enrollment ended before its lock was taken is skipped, not failed")
        void endedEnrollment_isSkipped() {
            // Arrange: the Mac was retired between the listing and its lock.
            DeviceEnrollment enrollment = anActiveEnrollment(UUID.randomUUID());
            when(deviceEnrollmentRepository.findByOrganizationIdAndStatusOrderByDeviceIdAsc(organizationId,
                    DeviceEnrollmentStatus.ACTIVE)).thenReturn(List.of(enrollment));
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(enrollment.getDeviceId(),
                    organizationId, DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.empty());
            storedVersions(null, null);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId))
                    .thenReturn(List.of(aProfile(FIREWALL_IDENTIFIER, 1), aProfile(PASSCODE_IDENTIFIER, 1)));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(true);

            // Act
            int queued = service.deliverBaseline(organizationId);

            // Assert
            assertThat(queued).isZero();
            verify(deviceProfileService, never()).installProfile(any(), any(), any());
            verify(deviceCommandService, never()).enqueue(any(), any(), any(), anyString());
        }
    }
}
