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
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import com.dd.plist.PropertyListParser;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceLoginProfile;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.helper.DeviceLoginProfileHelper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceLoginProfileRepository;
import com.korur.oba.shrine.device.service.DeviceCommandService;
import com.korur.oba.shrine.device.validator.DeviceLoginProfileValidator;
import com.korur.oba.shrine.device.validator.DeviceValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Claiming a Mac before its token is asked for, and queueing the profile that carries the token.
 *
 * Bigger picture:
 * The claim keeps two runs from asking for one Mac at once, and the token goes only into the signed profile, so
 * these tests check both the claim row and that the token reaches no log line.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Sending a Mac its login profile")
class DeviceLoginProfileServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant REQUESTED_AFTER = Instant.parse("2026-12-22T09:30:00Z");
    private static final Instant RETRY_BEFORE = Instant.parse("2026-12-21T10:00:00Z");
    private static final Instant TOKEN_EXPIRES_AT = Instant.parse("2026-12-23T10:00:00Z");
    private static final String TOKEN = "test-registration-token";
    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String TEAM_ID = "TEAMID0000";
    // Spelled out, so a changed identifier in production code fails these tests.
    private static final String LOGIN_APP_IDENTIFIER = "com.korur.login";
    private static final String PROFILE_IDENTIFIER = "com.korur.ulak.login";
    private static final String KEY_REQUEST_TYPE = "RequestType";
    private static final String KEY_PAYLOAD = "Payload";
    private static final String REQUEST_TYPE_INSTALL_PROFILE = "InstallProfile";
    private static final Instant EARLIER_CLAIM_AT = Instant.parse("2026-12-20T09:00:00Z");
    private static final Instant EARLIER_TOKEN_EXPIRES_AT = Instant.parse("2026-12-21T09:00:00Z");
    // A command not yet sent: queued, or postponed by the Mac.
    private static final List<DeviceCommandStatus> WAITING_STATUSES =
            List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.NOT_NOW);
    private static final int ONE_WAITING_PROFILE = 1;
    private static final int NO_WAITING_PROFILE = 0;

    @Mock
    private DeviceLoginProfileRepository deviceLoginProfileRepository;

    @Mock
    private DeviceCommandRepository deviceCommandRepository;

    @Mock
    private DeviceValidator deviceValidator;

    @Mock
    private DeviceLoginProfileValidator deviceLoginProfileValidator;

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private DeviceCommandService deviceCommandService;

    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final UUID enrollmentId = UUID.randomUUID();
    private DeviceLoginProfileServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceLoginProfileServiceImpl(deviceLoginProfileRepository, deviceCommandRepository,
                deviceValidator,
                deviceLoginProfileValidator, new DeviceLoginProfileHelper(loggingService),
                appleConnectionQueryService, deviceCommandService, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    /** A Mac of the organization that needs a profile, with the stored settings it is built from. */
    private DeviceLoginProfileTargetProjection aMacInNeed() {
        return new TestTarget(organizationId, deviceId, ISSUER, TEAM_ID);
    }

    @Nested
    @DisplayName("Claiming a Mac before its token is asked for")
    class ClaimMac {

        @Test
        @DisplayName("A Mac that still needs a profile comes back as the rule read it under the lock")
        void macInNeed_comesBackAsReadUnderTheLock() {
            // Arrange
            // Under the lock, the rule says the Mac needs a profile, half an hour and a day back from now.
            DeviceLoginProfileTargetProjection target = aMacInNeed();
            when(deviceLoginProfileRepository.findMacMissingLoginProfile(organizationId, deviceId,
                    LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE)).thenReturn(Optional.of(target));
            // The Mac was never claimed.
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the Mac is claimed.
            Optional<DeviceLoginProfileTargetProjection> claimedMac = service.claimMac(organizationId, deviceId);

            // Assert: the Mac comes back as read under the lock.
            assertThat(claimedMac).containsSame(target);
        }

        @Test
        @DisplayName("A Mac that needs its first profile gets a row holding the time of the claim")
        void macWithoutRow_startsARowWithTheClaimTime() {
            // Arrange
            // Under the lock, the rule says the Mac needs a profile.
            when(deviceLoginProfileRepository.findMacMissingLoginProfile(organizationId, deviceId,
                    LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE)).thenReturn(Optional.of(aMacInNeed()));
            // The Mac was never claimed.
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.empty());

            // Act: the Mac is claimed.
            service.claimMac(organizationId, deviceId);

            // Assert: a new row of this Mac of this organization holds the time of the claim and nothing sent yet.
            ArgumentCaptor<DeviceLoginProfile> savedRow = ArgumentCaptor.forClass(DeviceLoginProfile.class);
            verify(deviceLoginProfileRepository).save(savedRow.capture());
            assertThat(savedRow.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(savedRow.getValue().getDeviceId()).isEqualTo(deviceId);
            assertThat(savedRow.getValue().getRequestedAt()).isEqualTo(NOW);
            assertThat(savedRow.getValue().getLastCommandId()).isNull();
        }

        @Test
        @DisplayName("A Mac claimed before keeps its row and what was sent, with the time of the new claim")
        void macWithRow_keepsItsRowWithANewClaimTime() {
            // Arrange
            // The rule says the Mac needs a profile.
            when(deviceLoginProfileRepository.findMacMissingLoginProfile(organizationId, deviceId,
                    LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE)).thenReturn(Optional.of(aMacInNeed()));
            // The Mac has a row from an earlier profile.
            UUID earlierCommandId = UUID.randomUUID();
            DeviceLoginProfile storedRow = DeviceLoginProfile.builder().organizationId(organizationId)
                    .deviceId(deviceId).requestedAt(EARLIER_CLAIM_AT).issuer(ISSUER)
                    .teamId(TEAM_ID).tokenExpiresAt(EARLIER_TOKEN_EXPIRES_AT)
                    .lastCommandId(earlierCommandId).build();
            when(deviceLoginProfileRepository.findByDeviceIdAndOrganizationId(deviceId, organizationId))
                    .thenReturn(Optional.of(storedRow));

            // Act: the Mac is claimed.
            service.claimMac(organizationId, deviceId);

            // Assert: the same row is stored with the new time and still names the earlier command.
            verify(deviceLoginProfileRepository).save(storedRow);
            assertThat(storedRow.getRequestedAt()).isEqualTo(NOW);
            assertThat(storedRow.getLastCommandId()).isEqualTo(earlierCommandId);
        }

        @Test
        @DisplayName("A Mac that needs nothing any more, or that another run claimed, is left alone")
        void macThatNeedsNothing_isLeftAlone() {
            // Arrange: under the lock the rule finds nothing for the Mac.
            when(deviceLoginProfileRepository.findMacMissingLoginProfile(organizationId, deviceId,
                    LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE)).thenReturn(Optional.empty());

            // Act: the Mac is claimed.
            Optional<DeviceLoginProfileTargetProjection> claimedMac = service.claimMac(organizationId, deviceId);

            // Assert: nothing is claimed, and no row is read or stored.
            assertThat(claimedMac).isEmpty();
            verify(deviceLoginProfileRepository, never()).findByDeviceIdAndOrganizationId(any(), any());
            verify(deviceLoginProfileRepository, never()).save(any());
        }

        @Test
        @DisplayName("The device is locked before the rule is asked, so two runs never claim one Mac")
        void claim_locksTheDeviceBeforeAskingTheRule() {
            // Arrange: the rule finds nothing; only the order of the calls matters here.
            when(deviceLoginProfileRepository.findMacMissingLoginProfile(organizationId, deviceId,
                    LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE)).thenReturn(Optional.empty());

            // Act: the Mac is claimed.
            service.claimMac(organizationId, deviceId);

            // Assert: the device lock came first, then the rule.
            InOrder callOrder = inOrder(deviceValidator, deviceLoginProfileRepository);
            callOrder.verify(deviceValidator).ensureDeviceExistsForUpdate(organizationId, deviceId);
            callOrder.verify(deviceLoginProfileRepository).findMacMissingLoginProfile(organizationId, deviceId,
                    LOGIN_APP_IDENTIFIER, REQUESTED_AFTER, RETRY_BEFORE);
        }
    }

    @Nested
    @DisplayName("Queueing the login profile of a claimed Mac")
    class QueueLoginProfile {

        /** The Mac was claimed, signing returns the profile as it is, and the queue answers with this command. */
        private ArgumentCaptor<String> aClaimedMacWhoseCommandIsQueuedAs(DeviceLoginProfile claimRow,
                DeviceCommand queuedCommand) {
            when(deviceLoginProfileValidator.ensureMacClaimed(organizationId, deviceId, NOW)).thenReturn(claimRow);
            when(deviceValidator.ensureActiveEnrollment(organizationId, deviceId))
                    .thenReturn(DeviceEnrollment.builder().id(enrollmentId).build());
            when(appleConnectionQueryService.signProfile(eq(organizationId), any()))
                    .thenAnswer(call -> call.getArgument(1));
            ArgumentCaptor<String> commandPlist = ArgumentCaptor.forClass(String.class);
            when(deviceCommandService.enqueueProfileCommand(eq(organizationId), eq(deviceId),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), commandPlist.capture(), eq(PROFILE_IDENTIFIER),
                    eq(true))).thenReturn(queuedCommand);
            return commandPlist;
        }

        private DeviceLoginProfile aClaimRow() {
            return DeviceLoginProfile.builder().organizationId(organizationId).deviceId(deviceId).requestedAt(NOW)
                    .build();
        }

        @Test
        @DisplayName("The command the queue accepted is returned to the caller")
        void claimedMac_returnsTheQueuedCommand() {
            // Arrange: a claimed Mac whose command the queue accepts.
            DeviceCommand queuedCommand = DeviceCommand.builder().id(UUID.randomUUID()).build();
            aClaimedMacWhoseCommandIsQueuedAs(aClaimRow(), queuedCommand);

            // Act: the profile is queued with the token the login server issued.
            DeviceCommand sentCommand = service.queueLoginProfile(aMacInNeed(),
                    new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: the queued command comes back.
            assertThat(sentCommand).isSameAs(queuedCommand);
        }

        @Test
        @DisplayName("The Mac is sent an InstallProfile command whose signed profile carries its token and issuer")
        void claimedMac_getsAnInstallCommandWithItsProfile() throws Exception {
            // Arrange: a claimed Mac whose command the queue accepts.
            ArgumentCaptor<String> commandPlist = aClaimedMacWhoseCommandIsQueuedAs(aClaimRow(),
                    DeviceCommand.builder().id(UUID.randomUUID()).build());

            // Act: the profile is queued with the token the login server issued.
            service.queueLoginProfile(aMacInNeed(), new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: the command installs a profile, and the profile carries the token and the stored settings.
            NSDictionary installCommand = (NSDictionary) PropertyListParser.parse(
                    commandPlist.getValue().getBytes(StandardCharsets.UTF_8));
            assertThat(installCommand.objectForKey(KEY_REQUEST_TYPE).toJavaObject())
                    .isEqualTo(REQUEST_TYPE_INSTALL_PROFILE);
            String profile = new String(((NSData) installCommand.objectForKey(KEY_PAYLOAD)).bytes(),
                    StandardCharsets.UTF_8);
            assertThat(profile).contains(TOKEN, ISSUER, TEAM_ID);
        }

        @Test
        @DisplayName("The Mac's row keeps the settings, the expiry and the command of the profile")
        void claimedMac_rowRemembersWhatWasSent() {
            // Arrange: a claimed Mac whose command the queue accepts.
            DeviceLoginProfile claimRow = aClaimRow();
            DeviceCommand queuedCommand = DeviceCommand.builder().id(UUID.randomUUID()).build();
            aClaimedMacWhoseCommandIsQueuedAs(claimRow, queuedCommand);

            // Act: the profile is queued.
            service.queueLoginProfile(aMacInNeed(), new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: the claim row is stored with the issuer, team, expiry and command; the claim time stays.
            verify(deviceLoginProfileRepository).save(claimRow);
            assertThat(claimRow.getIssuer()).isEqualTo(ISSUER);
            assertThat(claimRow.getTeamId()).isEqualTo(TEAM_ID);
            assertThat(claimRow.getTokenExpiresAt()).isEqualTo(TOKEN_EXPIRES_AT);
            assertThat(claimRow.getLastCommandId()).isEqualTo(queuedCommand.getId());
            assertThat(claimRow.getRequestedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("A login profile still waiting for the Mac is cancelled before the new one is queued")
        void waitingLoginProfile_isCanceledBeforeTheNewOneIsQueued() {
            // Arrange: a claimed Mac with one login profile still waiting on its active enrollment.
            aClaimedMacWhoseCommandIsQueuedAs(aClaimRow(), DeviceCommand.builder().id(UUID.randomUUID()).build());
            when(deviceCommandRepository.cancelWaitingProfileCommands(enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE, PROFILE_IDENTIFIER, WAITING_STATUSES,
                    DeviceCommandStatus.CANCELED, NOW)).thenReturn(ONE_WAITING_PROFILE);

            // Act: the profile is queued.
            service.queueLoginProfile(aMacInNeed(), new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: the waiting login profile was cancelled first, then the new one was queued.
            InOrder callOrder = inOrder(deviceCommandRepository, deviceCommandService);
            callOrder.verify(deviceCommandRepository).cancelWaitingProfileCommands(enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE, PROFILE_IDENTIFIER, WAITING_STATUSES,
                    DeviceCommandStatus.CANCELED, NOW);
            callOrder.verify(deviceCommandService).enqueueProfileCommand(eq(organizationId), eq(deviceId),
                    eq(DeviceCommandRequestType.INSTALL_PROFILE), anyString(), eq(PROFILE_IDENTIFIER), eq(true));
        }

        @Test
        @DisplayName("A Mac with no waiting login profile still gets its new one")
        void noWaitingLoginProfile_newOneIsStillQueued() {
            // Arrange: a claimed Mac with nothing waiting, whose command the queue accepts.
            DeviceCommand queuedCommand = DeviceCommand.builder().id(UUID.randomUUID()).build();
            aClaimedMacWhoseCommandIsQueuedAs(aClaimRow(), queuedCommand);
            when(deviceCommandRepository.cancelWaitingProfileCommands(enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE, PROFILE_IDENTIFIER, WAITING_STATUSES,
                    DeviceCommandStatus.CANCELED, NOW)).thenReturn(NO_WAITING_PROFILE);

            // Act: the profile is queued.
            DeviceCommand sentCommand = service.queueLoginProfile(aMacInNeed(),
                    new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: nothing was cancelled, and the new command is queued and returned.
            assertThat(sentCommand).isSameAs(queuedCommand);
        }

        @Test
        @DisplayName("The device is locked before waiting login profiles are cancelled")
        void cancel_locksTheDeviceFirst() {
            // Arrange: a claimed Mac whose command the queue accepts; only the order of the calls matters here.
            aClaimedMacWhoseCommandIsQueuedAs(aClaimRow(), DeviceCommand.builder().id(UUID.randomUUID()).build());

            // Act: the profile is queued.
            service.queueLoginProfile(aMacInNeed(), new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: the device lock came first, then the cancel.
            InOrder callOrder = inOrder(deviceValidator, deviceCommandRepository);
            callOrder.verify(deviceValidator).ensureDeviceExistsForUpdate(organizationId, deviceId);
            callOrder.verify(deviceCommandRepository).cancelWaitingProfileCommands(enrollmentId,
                    DeviceCommandRequestType.INSTALL_PROFILE, PROFILE_IDENTIFIER, WAITING_STATUSES,
                    DeviceCommandStatus.CANCELED, NOW);
        }

        @Test
        @DisplayName("A Mac that was not claimed is refused before its profile is signed or queued")
        void unclaimedMac_isRefusedBeforeSigning() {
            // Arrange: the claim check refuses the Mac.
            when(deviceLoginProfileValidator.ensureMacClaimed(organizationId, deviceId, NOW)).thenThrow(
                    new InternalServerErrorException(ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED));

            // Act and Assert: the refusal reaches the caller, and nothing is signed, queued or stored.
            assertThatThrownBy(() -> service.queueLoginProfile(aMacInNeed(),
                    new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT)))
                    .isInstanceOf(InternalServerErrorException.class);
            verifyNoInteractions(appleConnectionQueryService, deviceCommandRepository);
            verify(deviceCommandService, never()).enqueueProfileCommand(any(), any(), any(), anyString(), any(),
                    anyBoolean());
            verify(deviceLoginProfileRepository, never()).save(any());
        }

        // Security guard: the token lets one Mac join the organization's login, so it must never reach a log.
        @Test
        @DisplayName("The registration token never reaches a log line")
        void registrationToken_neverReachesALogLine() {
            // Arrange: a claimed Mac whose command the queue accepts.
            aClaimedMacWhoseCommandIsQueuedAs(aClaimRow(), DeviceCommand.builder().id(UUID.randomUUID()).build());

            // Act: the profile is queued.
            service.queueLoginProfile(aMacInNeed(), new MacRegistrationToken(TOKEN, TOKEN_EXPIRES_AT));

            // Assert: no argument of any logging call holds the token.
            for (Invocation loggingCall : Mockito.mockingDetails(loggingService).getInvocations()) {
                assertThat(Arrays.deepToString(loggingCall.getArguments())).doesNotContain(TOKEN);
            }
        }
    }

    /** A Mac as the rule returns it; serial number and hardware UUID play no part in the profile. */
    private record TestTarget(UUID organizationId, UUID deviceId, String issuer, String teamId)
            implements DeviceLoginProfileTargetProjection {

        @Override
        public UUID getOrganizationId() {
            return organizationId;
        }

        @Override
        public UUID getDeviceId() {
            return deviceId;
        }

        @Override
        public String getSerialNumber() {
            return "C02TEST0000";
        }

        @Override
        public String getHardwareUuid() {
            return "00000000-0000-0000-0000-000000000001";
        }

        @Override
        public String getIssuer() {
            return issuer;
        }

        @Override
        public String getTeamId() {
            return teamId;
        }
    }
}
