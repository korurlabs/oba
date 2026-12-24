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
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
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
 * Mac gets one push however many commands it got, and a Mac retired meanwhile is skipped. A newly enrolled Mac
 * gets every stored baseline profile while another Mac is ACTIVE and regenerated ones otherwise, with the update
 * declarations stored before its synchronisation; a Mac whose profile list lacks a profile gets that one, and an
 * install still open is never queued twice. A ProfileList answer takes the baseline lock only while a baseline
 * profile is missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Delivering the device baseline to the Macs")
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
    private DeviceDeclarationRepository deviceDeclarationRepository;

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
    private DeviceBaselineRepository deviceBaselineRepository;

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineDeliveryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceBaselineDeliveryServiceImpl(deviceEnrollmentRepository, deviceProfileRepository,
                deviceDeclarationRepository, deviceCommandRepository, deviceBaselineProfileService,
                deviceUpdateDeclarationService, deviceProfileService, deviceCommandService, deviceActionCommandBuilder,
                deviceBaselineRepository, deviceRepository, loggingService);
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

    // Every baseline profile stored, except the firewall profile when it was never stored; returned in the order
    // a Mac installs them.
    private List<DeviceProfile> storedBaselineProfiles(boolean firewallStored) {
        DeviceProfile firewall = aProfile(FIREWALL_IDENTIFIER, 1);
        DeviceProfile passcode = aProfile(PASSCODE_IDENTIFIER, 1);
        DeviceProfile fileVaultEscrow = aProfile(FILEVAULT_ESCROW_IDENTIFIER, 1);
        DeviceProfile fileVault = aProfile(FILEVAULT_IDENTIFIER, 1);
        Optional<DeviceProfile> storedFirewall = Optional.empty();
        if (firewallStored) {
            storedFirewall = Optional.of(firewall);
        }
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FIREWALL_IDENTIFIER))
                .thenReturn(storedFirewall);
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, PASSCODE_IDENTIFIER))
                .thenReturn(Optional.of(passcode));
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FILEVAULT_ESCROW_IDENTIFIER))
                .thenReturn(Optional.of(fileVaultEscrow));
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, FILEVAULT_IDENTIFIER))
                .thenReturn(Optional.of(fileVault));
        return List.of(firewall, passcode, fileVaultEscrow, fileVault);
    }

    // Whether an install of the profile is still open for the enrollment.
    private void installOpen(UUID enrollmentId, String identifier, boolean open) {
        when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, identifier, DeviceConstant.OPEN_COMMAND_STATUSES))
                .thenReturn(open);
    }

    @Nested
    @DisplayName("deliverToNewMac: every baseline profile on enrollment")
    class DeliverToNewMac {

        private final UUID deviceId = UUID.randomUUID();
        private final UUID enrollmentId = UUID.randomUUID();

        // Whether a Mac other than the new one is ACTIVE, which kept the stored payloads current.
        private void anotherMacActive(boolean active) {
            when(deviceEnrollmentRepository.existsByOrganizationIdAndStatusAndDeviceIdNot(organizationId,
                    DeviceEnrollmentStatus.ACTIVE, deviceId)).thenReturn(active);
        }

        // Whether the update declarations were ever stored, told by their activation.
        private void declarationsStored(boolean stored) {
            Optional<DeviceDeclaration> activation = Optional.empty();
            if (stored) {
                activation = Optional.of(DeviceDeclaration.builder().id(UUID.randomUUID())
                        .organizationId(organizationId)
                        .identifier(DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER).build());
            }
            when(deviceDeclarationRepository.findByOrganizationIdAndIdentifier(organizationId,
                    DeviceUpdateDeclarationConstant.ACTIVATION_IDENTIFIER)).thenReturn(activation);
        }

        @Test
        @DisplayName("A new Mac gets every stored profile in install order, one synchronisation, then one push")
        void everyProfileStored_queuesEveryInstallThenOneSyncAndOnePush() {
            // Arrange: another Mac is ACTIVE, every payload is stored and nothing is open for the new enrollment.
            anotherMacActive(true);
            declarationsStored(true);
            List<DeviceProfile> profiles = storedBaselineProfiles(true);
            when(deviceActionCommandBuilder.buildDeclarativeManagement()).thenReturn(DECLARATIVE_MANAGEMENT_PLIST);

            // Act
            int queued = service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: the escrow profile comes before the FileVault profile, nothing is re-signed, and one push
            // follows the last command.
            assertThat(queued).isEqualTo(5);
            InOrder order = inOrder(deviceProfileService, deviceCommandService);
            for (DeviceProfile profile : profiles) {
                order.verify(deviceProfileService).installProfile(organizationId, deviceId, profile.getId(), false);
            }
            order.verify(deviceCommandService).enqueueProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST, null, false);
            order.verify(deviceCommandService).requestPush(organizationId, enrollmentId);
            verify(deviceBaselineProfileService, never()).saveBaselineProfiles(any());
            verify(deviceUpdateDeclarationService, never()).saveUpdateDeclarations(any());
        }

        @Test
        @DisplayName("A baseline changed while no Mac was ACTIVE reaches the next Mac as regenerated profiles")
        void baselineChangedWhileNoMacActive_installsRegeneratedProfiles() {
            // Arrange: the profiles were stored for a Mac that left; the passcode profile changed since then.
            anotherMacActive(false);
            declarationsStored(true);
            storedBaselineProfiles(true);
            List<DeviceProfile> regenerated = List.of(aProfile(FIREWALL_IDENTIFIER, 1),
                    aProfile(PASSCODE_IDENTIFIER, 2), aProfile(FILEVAULT_ESCROW_IDENTIFIER, 1),
                    aProfile(FILEVAULT_IDENTIFIER, 1));
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId)).thenReturn(regenerated);
            when(deviceActionCommandBuilder.buildDeclarativeManagement()).thenReturn(DECLARATIVE_MANAGEMENT_PLIST);

            // Act
            int queued = service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: the regenerated profiles are installed, and the declarations are stored before the sync.
            assertThat(queued).isEqualTo(5);
            for (DeviceProfile profile : regenerated) {
                verify(deviceProfileService).installProfile(organizationId, deviceId, profile.getId(), false);
            }
            InOrder order = inOrder(deviceUpdateDeclarationService, deviceCommandService);
            order.verify(deviceUpdateDeclarationService).saveUpdateDeclarations(organizationId);
            order.verify(deviceCommandService).enqueueProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST, null, false);
        }

        @Test
        @DisplayName("The first Mac of an organization on the defaults gets its update declarations stored first")
        void organizationOnDefaults_storesTheDeclarationsBeforeTheSync() {
            // Arrange: no Mac was ever ACTIVE, so neither the profiles nor the declarations were stored.
            anotherMacActive(false);
            declarationsStored(false);
            storedBaselineProfiles(false);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId)).thenReturn(List.of(
                    aProfile(FIREWALL_IDENTIFIER, 1), aProfile(PASSCODE_IDENTIFIER, 1),
                    aProfile(FILEVAULT_ESCROW_IDENTIFIER, 1), aProfile(FILEVAULT_IDENTIFIER, 1)));
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(true);
            when(deviceActionCommandBuilder.buildDeclarativeManagement()).thenReturn(DECLARATIVE_MANAGEMENT_PLIST);

            // Act
            service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: the synchronisation the Mac runs serves the declarations just stored.
            InOrder order = inOrder(deviceUpdateDeclarationService, deviceCommandService);
            order.verify(deviceUpdateDeclarationService).saveUpdateDeclarations(organizationId);
            order.verify(deviceCommandService).enqueueProfileCommand(organizationId, deviceId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DECLARATIVE_MANAGEMENT_PLIST, null, false);
            order.verify(deviceCommandService).requestPush(organizationId, enrollmentId);
        }

        @Test
        @DisplayName("Declarations never stored are stored for a new Mac even while another Mac is ACTIVE")
        void declarationsNeverStoredWithAnotherMac_storesThem() {
            // Arrange: the other Mac got its profiles through its profile list, never the declarations.
            anotherMacActive(true);
            declarationsStored(false);
            storedBaselineProfiles(true);

            // Act
            service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: the stored profiles stay as they are.
            verify(deviceUpdateDeclarationService).saveUpdateDeclarations(organizationId);
            verify(deviceBaselineProfileService, never()).saveBaselineProfiles(any());
        }

        @Test
        @DisplayName("Unchanged content keeps its versions, and no other Mac is locked, given a command or pushed")
        void unchangedContent_keepsVersionsAndReachesNoOtherMac() {
            // Arrange: no other Mac is ACTIVE and regenerating returns the stored versions unchanged.
            anotherMacActive(false);
            declarationsStored(true);
            List<DeviceProfile> stored = storedBaselineProfiles(true);
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId)).thenReturn(stored);
            when(deviceUpdateDeclarationService.saveUpdateDeclarations(organizationId)).thenReturn(false);

            // Act
            int queued = service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: the new Mac installs the stored versions; only its own enrollment is woken.
            assertThat(queued).isEqualTo(5);
            for (DeviceProfile profile : stored) {
                assertThat(profile.getVersion()).isEqualTo(1);
                verify(deviceProfileService).installProfile(organizationId, deviceId, profile.getId(), false);
            }
            verify(deviceProfileService, times(4)).installProfile(any(), eq(deviceId), any(), eq(false));
            verify(deviceCommandService, times(1)).requestPush(any(), any());
            verify(deviceCommandService).requestPush(organizationId, enrollmentId);
            verifyNoInteractions(deviceRepository);
            verify(deviceCommandRepository, never()).cancelWaitingProfileCommands(any(), any(), any(), any(), any(),
                    any());
            verify(deviceCommandRepository, never()).cancelWaitingCommands(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("When a profile was never stored, the profiles are saved from the baseline and installed")
        void profileNeverStored_savesTheProfilesFirst() {
            // Arrange: another Mac is ACTIVE, but the organization never stored its firewall profile.
            anotherMacActive(true);
            declarationsStored(true);
            storedBaselineProfiles(false);
            List<DeviceProfile> saved = List.of(aProfile(FIREWALL_IDENTIFIER, 1), aProfile(PASSCODE_IDENTIFIER, 1),
                    aProfile(FILEVAULT_ESCROW_IDENTIFIER, 1), aProfile(FILEVAULT_IDENTIFIER, 1));
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId)).thenReturn(saved);
            when(deviceActionCommandBuilder.buildDeclarativeManagement()).thenReturn(DECLARATIVE_MANAGEMENT_PLIST);

            // Act
            int queued = service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: every saved profile is installed.
            assertThat(queued).isEqualTo(5);
            for (DeviceProfile profile : saved) {
                verify(deviceProfileService).installProfile(organizationId, deviceId, profile.getId(), false);
            }
        }

        @Test
        @DisplayName("An install or synchronisation a renewed enrollment handed over is not queued again")
        void openCommands_areNotQueuedAgain() {
            // Arrange: the firewall install and a synchronisation are still open for the enrollment.
            anotherMacActive(true);
            declarationsStored(true);
            List<DeviceProfile> profiles = storedBaselineProfiles(true);
            installOpen(enrollmentId, FIREWALL_IDENTIFIER, true);
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndStatusIn(enrollmentId,
                    DeviceCommandRequestType.DECLARATIVE_MANAGEMENT, DeviceConstant.OPEN_COMMAND_STATUSES))
                    .thenReturn(true);

            // Act
            int queued = service.deliverToNewMac(organizationId, deviceId, enrollmentId);

            // Assert: only the three other profiles are queued, and the Mac is still woken.
            assertThat(queued).isEqualTo(3);
            verify(deviceProfileService, never()).installProfile(organizationId, deviceId, profiles.getFirst().getId(),
                    false);
            verify(deviceCommandService, never()).enqueueProfileCommand(any(), any(), any(), any(), any(),
                    anyBoolean());
            verify(deviceCommandService).requestPush(organizationId, enrollmentId);
        }
    }

    @Nested
    @DisplayName("deliverMissingProfiles: the baseline profiles a Mac's profile list lacks")
    class DeliverMissingProfiles {

        private final UUID deviceId = UUID.randomUUID();
        private final UUID enrollmentId = UUID.randomUUID();

        @Test
        @DisplayName("A Mac that lacks one baseline profile gets only that install, without a push")
        void macMissingOneProfile_queuesThatInstallWithoutPush() {
            // Arrange: the Mac lists every baseline profile except FileVault, and another organization's profile.
            List<DeviceProfile> profiles = storedBaselineProfiles(true);
            List<String> installed = List.of(FIREWALL_IDENTIFIER, PASSCODE_IDENTIFIER, FILEVAULT_ESCROW_IDENTIFIER,
                    "com.example.wifi");

            // Act
            int queued = service.deliverMissingProfiles(organizationId, deviceId, enrollmentId, installed);

            // Assert: the Mac is connected and fetches the install in this session, so no push is requested.
            assertThat(queued).isEqualTo(1);
            verify(deviceProfileService).installProfile(organizationId, deviceId, profiles.getLast().getId(), false);
            verify(deviceProfileService, times(1)).installProfile(any(), any(), any(), anyBoolean());
            verifyNoInteractions(deviceCommandService);
        }

        @Test
        @DisplayName("A Mac that lists every baseline profile gets nothing")
        void macWithEveryProfile_queuesNothing() {
            // Arrange
            storedBaselineProfiles(true);
            List<String> installed = List.of(FILEVAULT_IDENTIFIER, FIREWALL_IDENTIFIER, PASSCODE_IDENTIFIER,
                    FILEVAULT_ESCROW_IDENTIFIER);

            // Act
            int queued = service.deliverMissingProfiles(organizationId, deviceId, enrollmentId, installed);

            // Assert
            assertThat(queued).isZero();
            verifyNoInteractions(deviceProfileService, deviceCommandService, deviceBaselineProfileService);
        }

        @Test
        @DisplayName("A missing profile whose install is still open is not queued again, so installs never pile up")
        void openInstall_isNotQueuedAgain() {
            // Arrange: the Mac lacks the escrow profile, whose install it has not run yet.
            storedBaselineProfiles(true);
            installOpen(enrollmentId, FILEVAULT_ESCROW_IDENTIFIER, true);
            List<String> installed = List.of(FIREWALL_IDENTIFIER, PASSCODE_IDENTIFIER, FILEVAULT_IDENTIFIER);

            // Act
            int queued = service.deliverMissingProfiles(organizationId, deviceId, enrollmentId, installed);

            // Assert
            assertThat(queued).isZero();
            verifyNoInteractions(deviceProfileService);
        }

        @Test
        @DisplayName("A Mac of an organization that never stored the profiles gets them saved and installed")
        void profilesNeverStored_savesAndInstallsThem() {
            // Arrange: an organization on the defaults whose Mac enrolled before profiles were sent on enrollment.
            storedBaselineProfiles(false);
            List<DeviceProfile> saved = List.of(aProfile(FIREWALL_IDENTIFIER, 1), aProfile(PASSCODE_IDENTIFIER, 1),
                    aProfile(FILEVAULT_ESCROW_IDENTIFIER, 1), aProfile(FILEVAULT_IDENTIFIER, 1));
            when(deviceBaselineProfileService.saveBaselineProfiles(organizationId)).thenReturn(saved);

            // Act
            int queued = service.deliverMissingProfiles(organizationId, deviceId, enrollmentId, List.of());

            // Assert
            assertThat(queued).isEqualTo(4);
            for (DeviceProfile profile : saved) {
                verify(deviceProfileService).installProfile(organizationId, deviceId, profile.getId(), false);
            }
        }
    }

    @Nested
    @DisplayName("lockBaseline")
    class LockBaseline {

        @Test
        @DisplayName("Takes the organization's baseline lock under the key a baseline change uses")
        void organization_takesBaselineLock() {
            // Act
            service.lockBaseline(organizationId);

            // Assert
            verify(deviceBaselineRepository).lockBaseline("ulak-baseline:" + organizationId);
        }
    }

    @Nested
    @DisplayName("lockBaselineWhileProfilesMissing")
    class LockBaselineWhileProfilesMissing {

        @Test
        @DisplayName("A baseline profile never stored takes the baseline lock")
        void profileMissing_takesBaselineLock() {
            // Arrange: three of the four baseline profiles are stored.
            when(deviceProfileRepository.countByOrganizationIdAndIdentifierIn(organizationId,
                    DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER)).thenReturn(3L);

            // Act
            boolean locked = service.lockBaselineWhileProfilesMissing(organizationId);

            // Assert
            assertThat(locked).isTrue();
            verify(deviceBaselineRepository).lockBaseline("ulak-baseline:" + organizationId);
        }

        @Test
        @DisplayName("With every baseline profile stored, no baseline lock is taken")
        void nothingMissing_takesNoBaselineLock() {
            // Arrange: all four baseline profiles are stored.
            when(deviceProfileRepository.countByOrganizationIdAndIdentifierIn(organizationId,
                    DeviceConstant.BASELINE_PROFILE_INSTALL_ORDER)).thenReturn(4L);

            // Act
            boolean locked = service.lockBaselineWhileProfilesMissing(organizationId);

            // Assert
            assertThat(locked).isFalse();
            verifyNoInteractions(deviceBaselineRepository);
        }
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
