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
 * organization connects again, and a Mac that kept the profile through a removal is installed again. A waiting
 * install ends when the organization has no connection, and a Mac that lacks the profile then keeps no record
 * that expects it.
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

    // A stored WARP profile of the organization at the given version.
    private DeviceProfile aWarpProfileAtVersion(int version) {
        return DeviceProfile.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .identifier(WARP_IDENTIFIER).version(version).build();
    }

    // The Mac's install record of the profile at the status, with the targeted and the confirmed version.
    private DeviceProfileInstall anInstallRecord(DeviceProfile warpProfile, DeviceProfileInstallStatus status,
            Integer targetVersion, Integer installedVersion) {
        return DeviceProfileInstall.builder().organizationId(organizationId).deviceId(deviceId)
                .profileId(warpProfile.getId()).status(status).targetVersion(targetVersion)
                .installedVersion(installedVersion).build();
    }

    // The organization connected the team, and saving the profile built from it stores the given profile.
    private void anOrganizationConnectedToTeamSaving(String teamName, DeviceProfile savedProfile) {
        when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.of(teamName));
        when(deviceBaselineProfileHelper.buildWarpProfile(organizationId, teamName)).thenReturn(WARP_PLIST);
        when(deviceProfileService.saveProfile(organizationId, WARP_IDENTIFIER, "Ulak Cloudflare WARP", WARP_PLIST))
                .thenReturn(savedProfile);
    }

    // The organization has no Cloudflare connection, and the WARP profile saved while it had one is still stored.
    private void anOrganizationWithoutConnectionStoring(DeviceProfile storedProfile) {
        when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());
        when(deviceProfileRepository.findByOrganizationIdAndIdentifier(organizationId, WARP_IDENTIFIER))
                .thenReturn(Optional.of(storedProfile));
    }

    @Nested
    @DisplayName("Bringing the WARP profile to a Mac that answered its profile list")
    class DeliverWarpProfile {

        @Test
        @DisplayName("A Mac without the profile gets it built from the team, saved under the lock and queued")
        void profileNotListed_isSavedUnderLockAndQueued() {
            // Arrange: the organization connected the korur team, the Mac lists another profile only, and no
            // install is open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(1);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.INSTALL_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(false);

            // Act: the Mac answers its profile list.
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
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(anInstallRecord(warpProfile,
                    DeviceProfileInstallStatus.INSTALLED, 2, 2)));

            // Act: the Mac answers its profile list.
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: no install, no waiting install cancelled, no open install looked up, and the record unchanged.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verify(deviceCommandRepository, never()).cancelWaitingProfileCommands(any(),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), any(), any(), any(), any());
            verify(deviceCommandRepository, never()).existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    any(), eq(DeviceCommandRequestType.INSTALL_PROFILE), any(), any());
            verify(deviceProfileInstallRepository, never()).save(any());
        }

        @Test
        @DisplayName("A Mac that lists the profile in an older version gets the current one")
        void olderVersionConfirmed_isQueued() {
            // Arrange: the team changed, so version 2 is stored, but the Mac confirmed version 1; no install is
            // open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(anInstallRecord(warpProfile,
                    DeviceProfileInstallStatus.INSTALLED, 1, 1)));

            // Act: the Mac answers its profile list.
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
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur-labs", warpProfile);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(anInstallRecord(warpProfile,
                    DeviceProfileInstallStatus.INSTALLED, 1, 1)));

            // Act: the Mac answers its profile list.
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: built from the new team, the waiting installs cancelled, then version 2 queued.
            assertThat(queuedInstalls).isEqualTo(1);
            verify(deviceBaselineProfileHelper).buildWarpProfile(organizationId, "korur-labs");
            InOrder inOrder = inOrder(deviceCommandRepository, deviceProfileService);
            inOrder.verify(deviceCommandRepository).cancelWaitingProfileCommands(eq(enrollmentId),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), eq(WARP_IDENTIFIER),
                    eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES), eq(DeviceCommandStatus.CANCELED),
                    any(Instant.class));
            inOrder.verify(deviceProfileService).installProfile(organizationId, deviceId, warpProfile.getId(), false);
        }

        @Test
        @DisplayName("A Mac with a sent install of the profile still open gets no second one")
        void installStillOpen_queuesNothing() {
            // Arrange: the Mac lacks the profile, and an install of it was sent and is still unanswered.
            anOrganizationConnectedToTeamSaving("korur", aWarpProfileAtVersion(1));
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.INSTALL_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(true);

            // Act: the Mac answers its profile list.
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: nothing queued.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("An organization without a Cloudflare connection gets no WARP profile built, saved or queued")
        void noCloudflareConnection_buildsNothing() {
            // Arrange: the organization never connected Cloudflare, so no WARP profile is stored.
            when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.empty());

            // Act: the Mac answers its profile list.
            int queuedInstalls = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: no lock, no profile built, no install and no record read; only waiting installs are
            // cancelled.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileRepository, never()).lockProfile(any());
            verifyNoInteractions(deviceBaselineProfileHelper, deviceProfileService, deviceProfileInstallRepository);
            verify(deviceCommandRepository).cancelWaitingProfileCommands(any(),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), any(), any(), any(), any());
            verify(deviceCommandRepository, never()).cancelWaitingProfileCommands(any(),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), any(), any(), any(), any());
        }

        @Test
        @DisplayName("A deleted Cloudflare connection removes the profile from a Mac that lists it, without a push")
        void connectionDeleted_profileListed_queuesRemoval() {
            // Arrange: the organization deleted its connection, the Mac still lists the stored profile, and no
            // removal of it is open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(1);
            anOrganizationWithoutConnectionStoring(warpProfile);
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(false);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: a waiting install is cancelled first, so it cannot bring the profile back, then one removal
            // without its own push; nothing is built or installed, and the record is not stored.
            assertThat(queuedCommands).isEqualTo(1);
            InOrder inOrder = inOrder(deviceCommandRepository, deviceProfileService);
            inOrder.verify(deviceCommandRepository).cancelWaitingProfileCommands(eq(enrollmentId),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), eq(WARP_IDENTIFIER),
                    eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES), eq(DeviceCommandStatus.CANCELED),
                    any(Instant.class));
            inOrder.verify(deviceProfileService).removeProfile(organizationId, deviceId, warpProfile.getId(), false);
            verify(deviceProfileRepository, never()).lockProfile(any());
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verifyNoInteractions(deviceBaselineProfileHelper);
            verify(deviceProfileInstallRepository, never()).save(any());
        }

        @Test
        @DisplayName("A Mac with a removal of the profile still open gets no second one")
        void connectionDeleted_removalStillOpen_queuesNothing() {
            // Arrange: the connection is gone, the Mac still lists the profile, and a removal of it is open.
            anOrganizationWithoutConnectionStoring(aWarpProfileAtVersion(1));
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(true);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the open removal is left alone and nothing is queued.
            assertThat(queuedCommands).isZero();
            verify(deviceCommandRepository, never()).cancelWaitingProfileCommands(any(),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), any(), any(), any(), any());
            verifyNoInteractions(deviceProfileService);
        }

        @Test
        @DisplayName("A reconnect cancels a waiting removal, restores the confirmed install record and queues nothing")
        void reconnectWithWaitingRemoval_cancelsRemovalAndRestoresRecord() {
            // Arrange: the team is connected again at version 2, the Mac lists version 2, and the removal queued
            // while the connection was gone still waits as NOT_NOW, so its record is REMOVE_PENDING.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    2);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
            when(deviceCommandRepository.cancelWaitingProfileCommands(eq(enrollmentId),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), eq(WARP_IDENTIFIER),
                    eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES), eq(DeviceCommandStatus.CANCELED),
                    any(Instant.class))).thenReturn(1);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the record is read once, INSTALLED again with version 2 and stored, and the Mac on the
            // current version gets no extra install.
            assertThat(queuedCommands).isZero();
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALLED);
            assertThat(install.getInstalledVersion()).isEqualTo(2);
            verify(deviceProfileInstallRepository).findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId);
            verify(deviceProfileInstallRepository).save(install);
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verify(deviceProfileService, never()).removeProfile(any(), any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("A reconnect after a failed removal restores the install record of the Mac that kept the profile")
        void reconnectAfterFailedRemoval_restoresRecord() {
            // Arrange: the removal sent while the connection was gone failed, so the record is REMOVE_FAILED with
            // version 2 kept; the team is connected again, the Mac lists the profile, and no removal is open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_FAILED, 2,
                    2);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(false);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the record is INSTALLED with version 2 and stored, and nothing is queued.
            assertThat(queuedCommands).isZero();
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALLED);
            assertThat(install.getInstalledVersion()).isEqualTo(2);
            verify(deviceProfileInstallRepository).save(install);
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("A reconnect leaves the record of a sent removal that is still unanswered to its answer")
        void reconnectWithSentRemovalOpen_leavesRecord() {
            // Arrange: the team is connected again, the Mac lists version 2, and the removal was sent and is still
            // open, so its record stays REMOVE_PENDING.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    2);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.REMOVE_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(true);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of(WARP_IDENTIFIER));

            // Assert: the record keeps its status and is not stored, and nothing is queued.
            assertThat(queuedCommands).isZero();
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVE_PENDING);
            verify(deviceProfileInstallRepository, never()).save(any());
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
        }

        @Test
        @DisplayName("A reconnect with an older confirmed version leaves the record to the install of the current one")
        void reconnectWithWaitingRemoval_olderVersionConfirmed_installsCurrentVersion() {
            // Arrange: the Mac confirmed version 1, an install of version 2 was cancelled for a removal that still
            // waits, so the record is REMOVE_PENDING with target 2 and installed 1; no command is open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    1);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));

            // Act: the Mac answers its profile list.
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
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationConnectedToTeamSaving("korur", warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.REMOVE_PENDING, 2,
                    null);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));

            // Act: the Mac answers its profile list.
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
        void noConnectionWithWaitingInstall_profileNotListed_closesRecord() {
            // Arrange: the connection is gone and the Mac does not list the profile, while an install of version 2
            // queued before the deletion still waits, so the record is INSTALL_PENDING.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationWithoutConnectionStoring(warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.INSTALL_PENDING, 2,
                    1);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
            when(deviceCommandRepository.cancelWaitingProfileCommands(eq(enrollmentId),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), eq(WARP_IDENTIFIER),
                    eq(DeviceBaselineConstant.WAITING_COMMAND_STATUSES), eq(DeviceCommandStatus.CANCELED),
                    any(Instant.class))).thenReturn(1);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId,
                    List.of("com.korur.ulak.baseline.firewall"));

            // Assert: the record is REMOVED with no installed version and stored, and no removal is queued for a
            // profile the Mac lacks.
            assertThat(queuedCommands).isZero();
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVED);
            assertThat(install.getInstalledVersion()).isNull();
            verify(deviceProfileInstallRepository).save(install);
            verifyNoInteractions(deviceProfileService);
        }

        @Test
        @DisplayName("No connection closes the record of an install that failed after the connection was deleted")
        void noConnectionAfterFailedInstall_closesRecord() {
            // Arrange: the install sent before the deletion failed, so the record is INSTALL_FAILED with target 2;
            // the Mac does not list the profile and no install is open.
            DeviceProfile warpProfile = aWarpProfileAtVersion(2);
            anOrganizationWithoutConnectionStoring(warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.INSTALL_FAILED, 2,
                    null);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.INSTALL_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(false);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: the record is REMOVED with no installed version and stored.
            assertThat(queuedCommands).isZero();
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVED);
            assertThat(install.getInstalledVersion()).isNull();
            verify(deviceProfileInstallRepository).save(install);
        }

        @Test
        @DisplayName("No connection closes an installed record whose Mac no longer lists the profile")
        void noConnectionInstalledRecord_profileNotListed_closesRecord() {
            // Arrange: the record says version 1 is installed, but the Mac no longer lists the profile, and the
            // connection is gone.
            DeviceProfile warpProfile = aWarpProfileAtVersion(1);
            anOrganizationWithoutConnectionStoring(warpProfile);
            DeviceProfileInstall install = anInstallRecord(warpProfile, DeviceProfileInstallStatus.INSTALLED, 1, 1);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                    warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: the record is REMOVED with no installed version and stored, and no removal is queued.
            assertThat(queuedCommands).isZero();
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVED);
            assertThat(install.getInstalledVersion()).isNull();
            verify(deviceProfileInstallRepository).save(install);
            verifyNoInteractions(deviceProfileService);
        }

        @Test
        @DisplayName("No connection leaves the record of a sent install that is still unanswered to its answer")
        void noConnectionWithSentInstallOpen_leavesRecord() {
            // Arrange: the connection is gone, the Mac does not list the profile, and an install sent before the
            // deletion is still open.
            anOrganizationWithoutConnectionStoring(aWarpProfileAtVersion(2));
            when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(
                    enrollmentId, DeviceCommandRequestType.INSTALL_PROFILE, WARP_IDENTIFIER,
                    DeviceConstant.OPEN_COMMAND_STATUSES)).thenReturn(true);

            // Act: the Mac answers its profile list.
            int queuedCommands = service.deliverWarpProfile(organizationId, deviceId, enrollmentId, List.of());

            // Assert: the record is not stored, and nothing is queued.
            assertThat(queuedCommands).isZero();
            verify(deviceProfileInstallRepository, never()).save(any());
            verifyNoInteractions(deviceProfileService);
        }
    }
}
