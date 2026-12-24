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
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceBaselineConstant;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.helper.DeviceBaselineProfileHelper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.validator.DeviceWarpProfileValidator;

/**
 * Purpose:
 * Pins how the Cloudflare WARP profile reaches a Mac on its ProfileList answer: built from the organization's
 * team and saved under the profile lock, queued when the Mac lacks it or never confirmed the current version,
 * replacing a waiting install and never queued twice while a sent one is open, and removed again from a Mac
 * that still lists it once the organization has no Cloudflare connection. A waiting removal ends when the
 * organization connects again, and a waiting install ends when it has no connection.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Delivering the Cloudflare WARP profile to a Mac")
class DeviceWarpProfileServiceImplUnitTest {

    private static final String WARP_IDENTIFIER = "com.korur.ulak.warp";
    private static final String WARP_PLIST = "<plist>warp</plist>";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final UUID enrollmentId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionQueryService cloudflareConnectionQueryService;

    @Mock
    private DeviceBaselineProfileHelper deviceBaselineProfileHelper;

    @Mock
    private DeviceProfileRepository deviceProfileRepository;

    @Mock
    private DeviceProfileService deviceProfileService;

    @Mock
    private DeviceProfileInstallRepository deviceProfileInstallRepository;

    @Mock
    private DeviceCommandRepository deviceCommandRepository;

    @Mock
    private LoggingService loggingService;

    private DeviceWarpProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceWarpProfileServiceImpl(cloudflareConnectionQueryService,
                new DeviceWarpProfileValidator(loggingService), deviceBaselineProfileHelper, deviceProfileRepository,
                deviceProfileService, deviceProfileInstallRepository, deviceCommandRepository, loggingService);
    }

    // The organization connected the korur team, and saving the built profile stores it at the given version.
    private DeviceProfile storedWarpProfileAtVersion(int version) {
        return storedWarpProfileOfTeamAtVersion("korur", version);
    }

    // The organization's connection names the team, and saving the built profile stores it at the given version.
    private DeviceProfile storedWarpProfileOfTeamAtVersion(String teamName, int version) {
        DeviceProfile warpProfile = aWarpProfileAtVersion(version);
        when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.of(teamName));
        when(deviceBaselineProfileHelper.buildWarpProfile(organizationId, teamName)).thenReturn(WARP_PLIST);
        when(deviceProfileService.saveProfile(organizationId, WARP_IDENTIFIER, "Ulak Cloudflare WARP", WARP_PLIST))
                .thenReturn(warpProfile);
        return warpProfile;
    }

    // A stored WARP profile of the organization at the given version.
    private DeviceProfile aWarpProfileAtVersion(int version) {
        return DeviceProfile.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .identifier(WARP_IDENTIFIER).version(version).build();
    }

    // The Mac confirmed the given version of the profile.
    private void macConfirmedVersion(DeviceProfile warpProfile, Integer installedVersion) {
        installRecord(warpProfile, DeviceProfileInstallStatus.INSTALLED, installedVersion, installedVersion);
    }

    // The Mac's install record of the profile stands at the status and names the targeted and confirmed versions.
    private DeviceProfileInstall installRecord(DeviceProfile warpProfile, DeviceProfileInstallStatus status,
            Integer targetVersion, Integer installedVersion) {
        DeviceProfileInstall install = DeviceProfileInstall.builder().organizationId(organizationId)
                .deviceId(deviceId).profileId(warpProfile.getId()).status(status).targetVersion(targetVersion)
                .installedVersion(installedVersion).build();
        when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
        return install;
    }

    // Whether an install of the WARP profile is still open on the enrollment.
    private void installOpen(boolean open) {
        commandOpen(DeviceCommandRequestType.INSTALL_PROFILE, open);
    }

    // Whether a WARP command of the kind is still open on the enrollment.
    private void commandOpen(DeviceCommandRequestType requestType, boolean open) {
        when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                requestType, WARP_IDENTIFIER, DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(open);
    }

    // The waiting WARP installs of the enrollment are cancelled.
    private void verifyWaitingInstallsCanceled(InOrder inOrder) {
        inOrder.verify(deviceCommandRepository).cancelWaitingProfileCommands(eq(enrollmentId),
                eq(DeviceCommandRequestType.INSTALL_PROFILE), eq(WARP_IDENTIFIER),
                eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES), eq(DeviceCommandStatus.CANCELED),
                any(Instant.class));
    }

    // Cancelling the waiting WARP commands of the kind on the enrollment ends as many as given.
    private void waitingCommandsCanceled(DeviceCommandRequestType requestType, int canceled) {
        when(deviceCommandRepository.cancelWaitingProfileCommands(eq(enrollmentId), eq(requestType),
                eq(WARP_IDENTIFIER), eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES),
                eq(DeviceCommandStatus.CANCELED), any(Instant.class))).thenReturn(canceled);
    }

    // The waiting WARP commands of the kind on the enrollment are cancelled as many times as given.
    private void verifyWaitingCommandsCanceled(DeviceCommandRequestType requestType, int times) {
        verify(deviceCommandRepository, times(times)).cancelWaitingProfileCommands(
                eq(enrollmentId), eq(requestType), eq(WARP_IDENTIFIER),
                eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES), eq(DeviceCommandStatus.CANCELED),
                any(Instant.class));
    }

    @Nested
    @DisplayName("Bringing the WARP profile to a Mac that answered its profile list")
    class DeliverWarpProfile {

        @Test
        @DisplayName("A Mac without the profile gets it built from the team, saved under the lock and queued")
        void profileNotListed_isSavedUnderLockAndQueued() {
            // Arrange: the Mac lists another profile only, and no install is open.
            DeviceProfile warpProfile = storedWarpProfileAtVersion(1);
            installOpen(false);

            // Act
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of("com.korur.ulak.baseline.firewall"));

            // Assert: the lock of this organization's WARP profile is taken before the save, then one install
            // without its own push.
            assertThat(queuedInstalls).isEqualTo(1);
            InOrder inOrder = inOrder(deviceProfileRepository, deviceProfileService);
            inOrder.verify(deviceProfileRepository).lockProfile("ulak-profile:" + organizationId + ":"
                    + WARP_IDENTIFIER);
            inOrder.verify(deviceProfileService).saveProfile(organizationId, WARP_IDENTIFIER,
                    "Ulak Cloudflare WARP", WARP_PLIST);
            inOrder.verify(deviceProfileService).installProfile(organizationId, deviceId, warpProfile.getId(),
                    false);
        }

        @Test
        @DisplayName("A Mac that lists the profile and confirmed its current version gets nothing")
        void currentVersionConfirmed_queuesNothing() {
            // Arrange: the Mac lists the profile and confirmed version 2, the stored one.
            DeviceProfile warpProfile = storedWarpProfileAtVersion(2);
            macConfirmedVersion(warpProfile, 2);

            // Act
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: no install, no waiting install cancelled, and no open command looked up.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.INSTALL_PROFILE, 0);
            verify(deviceCommandRepository, never())
                    .existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(any(), any(), any(), any());
        }

        @Test
        @DisplayName("A Mac that lists the profile in an older version gets the current one")
        void olderVersionConfirmed_isQueued() {
            // Arrange: the team changed, so version 2 is stored, but the Mac confirmed version 1.
            DeviceProfile warpProfile = storedWarpProfileAtVersion(2);
            macConfirmedVersion(warpProfile, 1);
            installOpen(false);

            // Act
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the current version is queued.
            assertThat(queuedInstalls).isEqualTo(1);
            verify(deviceProfileService).installProfile(organizationId, deviceId, warpProfile.getId(), false);
        }

        @Test
        @DisplayName("A changed team domain rebuilds the profile and replaces a waiting install with the new version")
        void teamDomainChanged_replacesWaitingInstallWithNewVersion() {
            // Arrange: the team became korur-labs, so saving stores version 2; the Mac confirmed version 1, and
            // only waiting installs were open, which the cancel ends.
            DeviceProfile warpProfile = storedWarpProfileOfTeamAtVersion("korur-labs", 2);
            macConfirmedVersion(warpProfile, 1);
            installOpen(false);

            // Act
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: built from the new team, the waiting installs cancelled, then version 2 queued.
            assertThat(queuedInstalls).isEqualTo(1);
            verify(deviceBaselineProfileHelper).buildWarpProfile(organizationId, "korur-labs");
            InOrder inOrder = inOrder(deviceCommandRepository, deviceProfileService);
            verifyWaitingInstallsCanceled(inOrder);
            inOrder.verify(deviceProfileService).installProfile(organizationId, deviceId, warpProfile.getId(), false);
        }

        @Test
        @DisplayName("A Mac with a sent install of the profile still open gets no second one")
        void installStillOpen_queuesNothing() {
            // Arrange: the Mac lacks the profile, and an install of it was sent and is still unanswered.
            storedWarpProfileAtVersion(1);
            installOpen(true);

            // Act
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: nothing queued.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("An organization without a Cloudflare connection gets no WARP profile built, saved or queued")
        void noCloudflareConnection_buildsNothing() {
            // Arrange: the organization never connected Cloudflare.
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());

            // Act
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: no lock, no profile built, no install; only waiting installs are cancelled.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileRepository, never()).lockProfile(any());
            verifyNoInteractions(deviceBaselineProfileHelper, deviceProfileService, deviceProfileInstallRepository);
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.INSTALL_PROFILE, 1);
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.REMOVE_PROFILE, 0);
        }

        @Test
        @DisplayName("A deleted Cloudflare connection removes the profile from a Mac that lists it, without a push")
        void connectionDeleted_profileListed_queuesRemoval() {
            // Arrange: the organization deleted its connection, the Mac still lists the stored profile, and no
            // removal of it is open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(1);
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, WARP_IDENTIFIER))
                    .thenReturn(Optional.of(warpProfile));
            commandOpen(DeviceCommandRequestType.REMOVE_PROFILE, false);

            // Act
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: a waiting install is cancelled first, so it cannot bring the profile back, then one removal
            // without its own push; nothing is built or installed.
            assertThat(queuedCommands).isEqualTo(1);
            InOrder inOrder = inOrder(deviceCommandRepository, deviceProfileService);
            verifyWaitingInstallsCanceled(inOrder);
            inOrder.verify(deviceProfileService).removeProfile(organizationId, deviceId, warpProfile.getId(), false);
            verify(deviceProfileRepository, never()).lockProfile(any());
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verifyNoInteractions(deviceBaselineProfileHelper);
        }

        @Test
        @DisplayName("A Mac with a removal of the profile still open gets no second one")
        void connectionDeleted_removalStillOpen_queuesNothing() {
            // Arrange: the connection is gone, the Mac still lists the profile, and a removal of it is open.
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, WARP_IDENTIFIER))
                    .thenReturn(Optional.of(aWarpProfileAtVersion(1)));
            commandOpen(DeviceCommandRequestType.REMOVE_PROFILE, true);

            // Act
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the waiting installs are cancelled, the open removal is left alone, and nothing is queued.
            assertThat(queuedCommands).isZero();
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.INSTALL_PROFILE, 1);
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.REMOVE_PROFILE, 0);
            verifyNoInteractions(deviceProfileService);
        }

        @Test
        @DisplayName("A reconnect cancels a waiting removal, restores the confirmed install record and queues nothing")
        void reconnectWithWaitingRemoval_cancelsRemovalAndInstallsNothing() {
            // Arrange: the team is connected again at version 2, the Mac lists version 2, and the removal queued
            // while the connection was gone still waits as NOT_NOW, so its record is REMOVE_PENDING.
            DeviceProfile warpProfile = storedWarpProfileAtVersion(2);
            DeviceProfileInstall install = installRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    2);
            waitingCommandsCanceled(DeviceCommandRequestType.REMOVE_PROFILE, 1);

            // Act
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the removal is cancelled, the record is INSTALLED again with version 2 and stored, and the
            // Mac on the current version gets no extra install.
            assertThat(queuedCommands).isZero();
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.REMOVE_PROFILE, 1);
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALLED);
            assertThat(install.getInstalledVersion()).isEqualTo(2);
            verify(deviceProfileInstallRepository).save(install);
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verify(deviceProfileService, never()).removeProfile(any(), any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("A reconnect with an older confirmed version leaves the record to the install of the current one")
        void reconnectWithWaitingRemoval_olderVersionConfirmed_installsCurrentVersion() {
            // Arrange: the Mac confirmed version 1, an install of version 2 was cancelled for a removal that still
            // waits, so the record is REMOVE_PENDING with target 2 and installed 1; no install is open.
            DeviceProfile warpProfile = storedWarpProfileAtVersion(2);
            DeviceProfileInstall install = installRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    1);
            waitingCommandsCanceled(DeviceCommandRequestType.REMOVE_PROFILE, 1);
            installOpen(false);

            // Act
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the record is never set to INSTALLED with a version the Mac did not confirm, and version 2
            // is queued, whose install step moves the record on.
            assertThat(queuedCommands).isEqualTo(1);
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVE_PENDING);
            verify(deviceProfileInstallRepository, never()).save(any());
            verify(deviceProfileService).installProfile(organizationId, deviceId, warpProfile.getId(), false);
        }

        @Test
        @DisplayName("A reconnect without a confirmed version leaves the record to the install")
        void reconnectWithWaitingRemoval_noVersionConfirmed_installsCurrentVersion() {
            // Arrange: the Mac never confirmed a version, and the removal queued while the connection was gone
            // still waits, so the record is REMOVE_PENDING with target 2 and no installed version.
            DeviceProfile warpProfile = storedWarpProfileAtVersion(2);
            DeviceProfileInstall install = installRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    null);
            waitingCommandsCanceled(DeviceCommandRequestType.REMOVE_PROFILE, 1);
            installOpen(false);

            // Act
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the record keeps its status for the install step, and version 2 is queued.
            assertThat(queuedCommands).isEqualTo(1);
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVE_PENDING);
            verify(deviceProfileInstallRepository, never()).save(any());
            verify(deviceProfileService).installProfile(organizationId, deviceId, warpProfile.getId(), false);
        }

        @Test
        @DisplayName("No connection cancels a waiting install and closes its record when the Mac lacks the profile")
        void noConnectionWithWaitingInstall_profileNotListed_cancelsInstall() {
            // Arrange: the connection is gone and the Mac does not list the profile, while an install of version 2
            // queued before the deletion still waits, so the record is INSTALL_PENDING.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, WARP_IDENTIFIER))
                    .thenReturn(Optional.of(warpProfile));
            DeviceProfileInstall install = installRecord(warpProfile, DeviceProfileInstallStatus.INSTALL_PENDING, 2,
                    1);
            waitingCommandsCanceled(DeviceCommandRequestType.INSTALL_PROFILE, 1);

            // Act
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of("com.korur.ulak.baseline.firewall"));

            // Assert: the waiting install is cancelled, its record is REMOVED with no installed version and
            // stored, and no removal is queued for a profile the Mac lacks.
            assertThat(queuedCommands).isZero();
            verifyWaitingCommandsCanceled(DeviceCommandRequestType.INSTALL_PROFILE, 1);
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVED);
            assertThat(install.getInstalledVersion()).isNull();
            verify(deviceProfileInstallRepository).save(install);
            verifyNoInteractions(deviceProfileService);
        }
    }
}
