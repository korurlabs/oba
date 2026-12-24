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
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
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
 * never queued twice while an install is open, and neither built nor queued without a Cloudflare connection.
 *
 * @docType TEST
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
        DeviceProfile warpProfile = DeviceProfile.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .identifier(WARP_IDENTIFIER).version(version).build();
        when(cloudflareConnectionQueryService.findTeamName(organizationId)).thenReturn(Optional.of("korur"));
        when(deviceBaselineProfileHelper.buildWarpProfile(organizationId, "korur")).thenReturn(WARP_PLIST);
        when(deviceProfileService.saveProfile(organizationId, WARP_IDENTIFIER, "Ulak Cloudflare WARP", WARP_PLIST))
                .thenReturn(warpProfile);
        return warpProfile;
    }

    // The Mac confirmed the given version of the profile.
    private void macConfirmedVersion(DeviceProfile warpProfile, Integer installedVersion) {
        DeviceProfileInstall install = DeviceProfileInstall.builder().organizationId(organizationId)
                .deviceId(deviceId).profileId(warpProfile.getId()).installedVersion(installedVersion).build();
        when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(deviceId,
                warpProfile.getId(), organizationId)).thenReturn(Optional.of(install));
    }

    // Whether an install of the WARP profile is still open on the enrollment.
    private void installOpen(boolean open) {
        when(deviceCommandRepository.existsByEnrollmentIdAndRequestTypeAndProfileIdentifierAndStatusIn(enrollmentId,
                DeviceCommandRequestType.INSTALL_PROFILE, WARP_IDENTIFIER, DeviceConstant.OPEN_COMMAND_STATUSES))
                .thenReturn(open);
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

            // Assert: no install, and no open command is looked up.
            assertThat(queuedInstalls).isZero();
            verify(deviceProfileService, never()).installProfile(any(), any(), any(), anyBoolean());
            verifyNoInteractions(deviceCommandRepository);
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
        @DisplayName("A Mac with an install of the profile still open gets no second one")
        void installStillOpen_queuesNothing() {
            // Arrange: the Mac lacks the profile, but an install of it is still waiting.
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

            // Assert: no lock, no profile, no install.
            assertThat(queuedInstalls).isZero();
            verifyNoInteractions(deviceBaselineProfileHelper, deviceProfileRepository, deviceProfileService,
                    deviceProfileInstallRepository, deviceCommandRepository);
        }
    }
}
