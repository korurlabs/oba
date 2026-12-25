package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.mdm.helper.DeviceActionCommandBuilder;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceProfile;
import com.korur.oba.shrine.device.entity.DeviceProfileInstall;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceProfileInstallStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.repository.DeviceProfileInstallRepository;
import com.korur.oba.shrine.device.repository.DeviceProfileRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DeviceValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeviceProfileServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final String IDENTIFIER = "com.korur.ulak.passcode";
    private static final String DISPLAY_NAME = "Passcode";
    private static final String PAYLOAD = "<plist><dict><key>PayloadIdentifier</key></dict></plist>";
    private static final byte[] SIGNED = {1, 2, 3};

    @Mock
    private DeviceProfileRepository deviceProfileRepository;

    @Mock
    private DeviceProfileInstallRepository deviceProfileInstallRepository;

    @Mock
    private DeviceCommandService deviceCommandService;

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private DeviceValidator deviceValidator;

    @Mock
    private LoggingService loggingService;

    private DeviceProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceProfileServiceImpl(deviceProfileRepository, deviceProfileInstallRepository,
                deviceCommandService, appleConnectionQueryService, deviceValidator, new DeviceActionCommandBuilder(loggingService),
                loggingService);
    }

    private static DeviceProfile aStoredProfile(int version, String payload) {
        DeviceProfile profile = DeviceProfile.builder()
                .organizationId(ORGANIZATION_ID)
                .identifier(IDENTIFIER)
                .displayName(DISPLAY_NAME)
                .version(version)
                .payloadPlist(payload)
                .payloadSha256(DigestUtils.sha256Hex(payload.getBytes(StandardCharsets.UTF_8)))
                .signedProfileBase64("c3RvcmVk")
                .build();
        profile.setId(UUID.randomUUID());
        return profile;
    }

    @Nested
    @DisplayName("saveProfile")
    class SaveProfile {

        @Test
        @DisplayName("A first save stores version 1 with its hash and the signed bytes")
        void firstSave_storesVersionOneSigned() {
            // Arrange: no profile with the identifier yet.
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.empty());
            when(appleConnectionQueryService.signProfile(ORGANIZATION_ID, PAYLOAD.getBytes(StandardCharsets.UTF_8)))
                    .thenReturn(SIGNED);
            when(deviceProfileRepository.save(any(DeviceProfile.class))).thenAnswer(call -> call.getArgument(0));

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, DISPLAY_NAME, PAYLOAD);

            // Assert
            assertThat(saved.getVersion()).isEqualTo(1);
            assertThat(saved.getOrganizationId()).isEqualTo(ORGANIZATION_ID);
            assertThat(saved.getIdentifier()).isEqualTo(IDENTIFIER);
            assertThat(saved.getPayloadSha256())
                    .isEqualTo(DigestUtils.sha256Hex(PAYLOAD.getBytes(StandardCharsets.UTF_8)));
            assertThat(saved.getSignedProfileBase64()).isEqualTo(Base64.getEncoder().encodeToString(SIGNED));
        }

        @Test
        @DisplayName("The same payload and name saved again keep the version and are not signed again")
        void samePayload_keepsTheVersion() {
            // Arrange: the stored profile has the same content.
            DeviceProfile stored = aStoredProfile(3, PAYLOAD);
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, DISPLAY_NAME, PAYLOAD);

            // Assert
            assertThat(saved).isSameAs(stored);
            assertThat(saved.getVersion()).isEqualTo(3);
            verify(appleConnectionQueryService, never()).signProfile(any(), any());
            verify(deviceProfileRepository, never()).save(any());
        }

        @Test
        @DisplayName("A changed payload raises the version by one and replaces the signature")
        void changedPayload_raisesTheVersion() {
            // Arrange: the stored profile has older content.
            DeviceProfile stored = aStoredProfile(3, "<plist>older</plist>");
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(appleConnectionQueryService.signProfile(ORGANIZATION_ID, PAYLOAD.getBytes(StandardCharsets.UTF_8)))
                    .thenReturn(SIGNED);
            when(deviceProfileRepository.save(stored)).thenReturn(stored);

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, DISPLAY_NAME, PAYLOAD);

            // Assert
            assertThat(saved.getVersion()).isEqualTo(4);
            assertThat(saved.getPayloadPlist()).isEqualTo(PAYLOAD);
            assertThat(saved.getSignedProfileBase64()).isEqualTo(Base64.getEncoder().encodeToString(SIGNED));
        }

        @Test
        @DisplayName("A changed name with the same payload also raises the version")
        void changedName_raisesTheVersion() {
            // Arrange: same payload, other name.
            DeviceProfile stored = aStoredProfile(1, PAYLOAD);
            when(deviceProfileRepository.findByOrganizationIdAndIdentifier(ORGANIZATION_ID, IDENTIFIER))
                    .thenReturn(Optional.of(stored));
            when(appleConnectionQueryService.signProfile(ORGANIZATION_ID, PAYLOAD.getBytes(StandardCharsets.UTF_8)))
                    .thenReturn(SIGNED);
            when(deviceProfileRepository.save(stored)).thenReturn(stored);

            // Act
            DeviceProfile saved = service.saveProfile(ORGANIZATION_ID, IDENTIFIER, "Screen lock", PAYLOAD);

            // Assert
            assertThat(saved.getVersion()).isEqualTo(2);
            assertThat(saved.getDisplayName()).isEqualTo("Screen lock");
        }
    }

    private static final UUID DEVICE_ID = UUID.randomUUID();

    private static DeviceCommand aCommand(DeviceCommandRequestType requestType, DeviceCommandStatus status) {
        DeviceCommand command = DeviceCommand.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(DEVICE_ID)
                .requestType(requestType)
                .status(status)
                .build();
        command.setId(UUID.randomUUID());
        return command;
    }

    private static DeviceProfileInstall anInstall(DeviceProfileInstallStatus status, Integer targetVersion,
            Integer installedVersion, UUID lastCommandId) {
        return DeviceProfileInstall.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(DEVICE_ID)
                .profileId(UUID.randomUUID())
                .status(status)
                .targetVersion(targetVersion)
                .installedVersion(installedVersion)
                .lastCommandId(lastCommandId)
                .build();
    }

    @Nested
    @DisplayName("installProfile")
    class InstallProfile {

        @Test
        @DisplayName("Installing queues InstallProfile with the signed bytes and marks the target version pending")
        void knownProfile_queuesTheSignedProfileAndRecordsTheTarget() {
            // Arrange: version 2 of a profile; the Mac runs version 1.
            DeviceProfile profile = aStoredProfile(2, PAYLOAD);
            profile.setSignedProfileBase64(Base64.getEncoder().encodeToString(SIGNED));
            DeviceCommand queued = aCommand(DeviceCommandRequestType.INSTALL_PROFILE, DeviceCommandStatus.QUEUED);
            DeviceProfileInstall install = anInstall(DeviceProfileInstallStatus.INSTALLED, 1, 1, UUID.randomUUID());
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profile.getId())).thenReturn(profile);
            when(deviceCommandService.enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), anyString(), eq(IDENTIFIER), eq(true)))
                    .thenReturn(queued);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(DEVICE_ID,
                    profile.getId(), ORGANIZATION_ID)).thenReturn(Optional.of(install));

            // Act: the profile is installed on the Mac.
            DeviceCommand command = service.installProfile(ORGANIZATION_ID, DEVICE_ID, profile.getId(), true);

            // Assert: the plist carries the signed bytes as data, and the row waits for version 2.
            ArgumentCaptor<String> plist = ArgumentCaptor.forClass(String.class);
            verify(deviceCommandService).enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), plist.capture(), eq(IDENTIFIER), eq(true));
            assertThat(plist.getValue()).contains("<string>InstallProfile</string>")
                    .contains("<key>Payload</key>").contains(Base64.getEncoder().encodeToString(SIGNED));
            assertThat(command).isSameAs(queued);
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALL_PENDING);
            assertThat(install.getTargetVersion()).isEqualTo(2);
            assertThat(install.getInstalledVersion()).isEqualTo(1);
            assertThat(install.getLastCommandId()).isEqualTo(queued.getId());
            verify(deviceProfileInstallRepository).save(install);
        }

        @Test
        @DisplayName("A first install starts a row pending for the profile's version with nothing installed")
        void profileNeverQueued_startsARowPendingForTheVersion() {
            // Arrange: version 2 of a profile that no command ever reached on this Mac.
            DeviceProfile profile = aStoredProfile(2, PAYLOAD);
            profile.setSignedProfileBase64(Base64.getEncoder().encodeToString(SIGNED));
            DeviceCommand queued = aCommand(DeviceCommandRequestType.INSTALL_PROFILE, DeviceCommandStatus.QUEUED);
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profile.getId())).thenReturn(profile);
            when(deviceCommandService.enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), anyString(), eq(IDENTIFIER), eq(true)))
                    .thenReturn(queued);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(DEVICE_ID,
                    profile.getId(), ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act: the profile is installed on the Mac.
            service.installProfile(ORGANIZATION_ID, DEVICE_ID, profile.getId(), true);

            // Assert: a new row waits for version 2, and nothing is installed yet.
            ArgumentCaptor<DeviceProfileInstall> saved = ArgumentCaptor.forClass(DeviceProfileInstall.class);
            verify(deviceProfileInstallRepository).save(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALL_PENDING);
            assertThat(saved.getValue().getTargetVersion()).isEqualTo(2);
            assertThat(saved.getValue().getInstalledVersion()).isNull();
            assertThat(saved.getValue().getLastCommandId()).isEqualTo(queued.getId());
        }

        @Test
        @DisplayName("A profile the organization does not have is refused and nothing is queued")
        void unknownProfile_queuesNothing() {
            // Arrange: the validator refuses the profile.
            UUID profileId = UUID.randomUUID();
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profileId))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PROFILE_FOUND));

            // Act and Assert: the refusal reaches the caller and no command waits for the Mac.
            assertThatThrownBy(() -> service.installProfile(ORGANIZATION_ID, DEVICE_ID, profileId, true))
                    .isInstanceOf(NotFoundException.class);
            verify(deviceCommandService, never()).enqueueProfileCommand(any(), any(), any(), any(), any(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("installProfile without its own push")
    class InstallProfileWithoutPush {

        @Test
        @DisplayName("Installing without a push queues the command without one and marks the target version pending")
        void knownProfile_queuesWithoutPushAndRecordsTheTarget() {
            // Arrange: version 2 of a profile that no command ever reached on this Mac.
            DeviceProfile profile = aStoredProfile(2, PAYLOAD);
            profile.setSignedProfileBase64(Base64.getEncoder().encodeToString(SIGNED));
            DeviceCommand queued = aCommand(DeviceCommandRequestType.INSTALL_PROFILE, DeviceCommandStatus.QUEUED);
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profile.getId())).thenReturn(profile);
            when(deviceCommandService.enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), anyString(), eq(IDENTIFIER), eq(false)))
                    .thenReturn(queued);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(DEVICE_ID,
                    profile.getId(), ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act: the profile is installed on the Mac, which the caller pushes later.
            DeviceCommand command = service.installProfile(ORGANIZATION_ID, DEVICE_ID, profile.getId(), false);

            // Assert: the command asked for no push of its own, and the row waits for version 2.
            verify(deviceCommandService, never()).enqueueProfileCommand(any(), any(), any(), any(), any(), eq(true));
            assertThat(command).isSameAs(queued);
            ArgumentCaptor<DeviceProfileInstall> saved = ArgumentCaptor.forClass(DeviceProfileInstall.class);
            verify(deviceProfileInstallRepository).save(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALL_PENDING);
            assertThat(saved.getValue().getTargetVersion()).isEqualTo(2);
            assertThat(saved.getValue().getLastCommandId()).isEqualTo(queued.getId());
        }
    }

    @Nested
    @DisplayName("removeProfile")
    class RemoveProfile {

        @Test
        @DisplayName("Removing queues RemoveProfile by identifier and starts a row when none exists")
        void profileNeverQueued_queuesByIdentifierAndStartsARow() {
            // Arrange: no command was ever queued for the profile on this Mac.
            DeviceProfile profile = aStoredProfile(1, PAYLOAD);
            DeviceCommand queued = aCommand(DeviceCommandRequestType.REMOVE_PROFILE, DeviceCommandStatus.QUEUED);
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profile.getId())).thenReturn(profile);
            when(deviceCommandService.enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), anyString(), eq(IDENTIFIER), eq(true)))
                    .thenReturn(queued);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(DEVICE_ID,
                    profile.getId(), ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act: the profile is removed from the Mac.
            service.removeProfile(ORGANIZATION_ID, DEVICE_ID, profile.getId(), true);

            // Assert: the plist names the profile, and a new row waits for the removal.
            ArgumentCaptor<String> plist = ArgumentCaptor.forClass(String.class);
            verify(deviceCommandService).enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), plist.capture(), eq(IDENTIFIER), eq(true));
            assertThat(plist.getValue()).contains("<string>RemoveProfile</string>")
                    .contains("<string>" + IDENTIFIER + "</string>");
            ArgumentCaptor<DeviceProfileInstall> saved = ArgumentCaptor.forClass(DeviceProfileInstall.class);
            verify(deviceProfileInstallRepository).save(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVE_PENDING);
            assertThat(saved.getValue().getProfileId()).isEqualTo(profile.getId());
            assertThat(saved.getValue().getDeviceId()).isEqualTo(DEVICE_ID);
            assertThat(saved.getValue().getLastCommandId()).isEqualTo(queued.getId());
        }

        @Test
        @DisplayName("Removing an installed profile marks the row pending and keeps the version it aimed at")
        void installedProfile_marksRemovalPendingAndKeepsTheVersions() {
            // Arrange: the Mac runs version 1, which its row aimed at; the caller runs in the Mac's check-in.
            DeviceProfile profile = aStoredProfile(1, PAYLOAD);
            DeviceCommand queued = aCommand(DeviceCommandRequestType.REMOVE_PROFILE, DeviceCommandStatus.QUEUED);
            DeviceProfileInstall install = anInstall(DeviceProfileInstallStatus.INSTALLED, 1, 1, UUID.randomUUID());
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profile.getId())).thenReturn(profile);
            when(deviceCommandService.enqueueProfileCommand(eq(ORGANIZATION_ID), eq(DEVICE_ID),
                    eq(DeviceCommandRequestType.REMOVE_PROFILE), anyString(), eq(IDENTIFIER), eq(false)))
                    .thenReturn(queued);
            when(deviceProfileInstallRepository.findByDeviceIdAndProfileIdAndOrganizationId(DEVICE_ID,
                    profile.getId(), ORGANIZATION_ID)).thenReturn(Optional.of(install));

            // Act: the profile is removed from the Mac.
            service.removeProfile(ORGANIZATION_ID, DEVICE_ID, profile.getId(), false);

            // Assert: the command asks for no push, and the row waits for the removal and still names version 1 as
            // target and installed.
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVE_PENDING);
            assertThat(install.getTargetVersion()).isEqualTo(1);
            assertThat(install.getInstalledVersion()).isEqualTo(1);
            assertThat(install.getLastCommandId()).isEqualTo(queued.getId());
            verify(deviceProfileInstallRepository).save(install);
        }

        @Test
        @DisplayName("A profile the organization does not have is refused and nothing is queued")
        void unknownProfile_queuesNothing() {
            // Arrange: the validator refuses the profile.
            UUID profileId = UUID.randomUUID();
            when(deviceValidator.ensureProfileExists(ORGANIZATION_ID, profileId))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_PROFILE_FOUND));

            // Act and Assert: the refusal reaches the caller and no command waits for the Mac.
            assertThatThrownBy(() -> service.removeProfile(ORGANIZATION_ID, DEVICE_ID, profileId, true))
                    .isInstanceOf(NotFoundException.class);
            verify(deviceCommandService, never()).enqueueProfileCommand(any(), any(), any(), any(), any(), anyBoolean());
        }
    }

    @Nested
    @DisplayName("recordCommandResult")
    class RecordCommandResult {

        @Test
        @DisplayName("An acknowledged install records the target version as installed")
        void acknowledgedInstall_recordsTheInstalledVersion() {
            // Arrange: the Mac acknowledged the install of version 2 while running version 1.
            DeviceCommand command = aCommand(DeviceCommandRequestType.INSTALL_PROFILE,
                    DeviceCommandStatus.ACKNOWLEDGED);
            DeviceProfileInstall install = anInstall(DeviceProfileInstallStatus.INSTALL_PENDING, 2, 1,
                    command.getId());
            when(deviceProfileInstallRepository.findByLastCommandIdAndOrganizationId(command.getId(),
                    ORGANIZATION_ID)).thenReturn(Optional.of(install));

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: version 2 is installed and stored.
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALLED);
            assertThat(install.getInstalledVersion()).isEqualTo(2);
            verify(deviceProfileInstallRepository).save(install);
        }

        @Test
        @DisplayName("A failed install is marked failed and keeps the version installed before")
        void failedInstall_keepsThePreviousVersion() {
            // Arrange: the Mac refused the install of version 2 while running version 1.
            DeviceCommand command = aCommand(DeviceCommandRequestType.INSTALL_PROFILE, DeviceCommandStatus.ERROR);
            DeviceProfileInstall install = anInstall(DeviceProfileInstallStatus.INSTALL_PENDING, 2, 1,
                    command.getId());
            when(deviceProfileInstallRepository.findByLastCommandIdAndOrganizationId(command.getId(),
                    ORGANIZATION_ID)).thenReturn(Optional.of(install));

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: the row is failed and still names version 1.
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.INSTALL_FAILED);
            assertThat(install.getInstalledVersion()).isEqualTo(1);
        }

        @Test
        @DisplayName("An acknowledged removal clears the installed version")
        void acknowledgedRemoval_clearsTheInstalledVersion() {
            // Arrange: the Mac acknowledged the removal of version 1.
            DeviceCommand command = aCommand(DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.ACKNOWLEDGED);
            DeviceProfileInstall install = anInstall(DeviceProfileInstallStatus.REMOVE_PENDING, 1, 1,
                    command.getId());
            when(deviceProfileInstallRepository.findByLastCommandIdAndOrganizationId(command.getId(),
                    ORGANIZATION_ID)).thenReturn(Optional.of(install));

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: the profile is removed and no version is installed.
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVED);
            assertThat(install.getInstalledVersion()).isNull();
        }

        @Test
        @DisplayName("A failed removal is marked failed and keeps the installed version")
        void failedRemoval_keepsTheInstalledVersion() {
            // Arrange: the Mac could not read the RemoveProfile command for version 1.
            DeviceCommand command = aCommand(DeviceCommandRequestType.REMOVE_PROFILE,
                    DeviceCommandStatus.COMMAND_FORMAT_ERROR);
            DeviceProfileInstall install = anInstall(DeviceProfileInstallStatus.REMOVE_PENDING, 1, 1,
                    command.getId());
            when(deviceProfileInstallRepository.findByLastCommandIdAndOrganizationId(command.getId(),
                    ORGANIZATION_ID)).thenReturn(Optional.of(install));

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: the row is failed and still names version 1.
            assertThat(install.getStatus()).isEqualTo(DeviceProfileInstallStatus.REMOVE_FAILED);
            assertThat(install.getInstalledVersion()).isEqualTo(1);
        }

        @Test
        @DisplayName("An answer to a command a newer one replaced changes nothing")
        void supersededAnswer_changesNothing() {
            // Arrange: no row names the command as its last one.
            DeviceCommand command = aCommand(DeviceCommandRequestType.INSTALL_PROFILE,
                    DeviceCommandStatus.ACKNOWLEDGED);
            when(deviceProfileInstallRepository.findByLastCommandIdAndOrganizationId(command.getId(),
                    ORGANIZATION_ID)).thenReturn(Optional.empty());

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: no row is written.
            verify(deviceProfileInstallRepository, never()).save(any());
        }

        @Test
        @DisplayName("An answer to a command that is not a profile command is not looked up")
        void otherCommand_isNotLookedUp() {
            // Arrange: an acknowledged SecurityInfo.
            DeviceCommand command = aCommand(DeviceCommandRequestType.SECURITY_INFO, DeviceCommandStatus.ACKNOWLEDGED);

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: no profile row is read.
            verify(deviceProfileInstallRepository, never()).findByLastCommandIdAndOrganizationId(any(), any());
        }

        @Test
        @DisplayName("A profile command that is not answered yet is not looked up")
        void openStatus_isNotLookedUp() {
            // Arrange: the Mac said NotNow to an install.
            DeviceCommand command = aCommand(DeviceCommandRequestType.INSTALL_PROFILE, DeviceCommandStatus.NOT_NOW);

            // Act: the answer is recorded.
            service.recordCommandResult(command);

            // Assert: no profile row is read.
            verify(deviceProfileInstallRepository, never()).findByLastCommandIdAndOrganizationId(any(), any());
        }
    }
}
