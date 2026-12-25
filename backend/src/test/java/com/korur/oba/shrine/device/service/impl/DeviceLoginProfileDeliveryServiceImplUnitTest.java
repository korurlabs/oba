package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Unit tests of the delivery of one Mac's login profile: the claim, the token and the queued profile.
 *
 * Bigger picture:
 * The claim keeps two runs from asking for two tokens for one Mac, and the token reaches only the queued profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Delivering a login profile to one Mac")
class DeviceLoginProfileDeliveryServiceImplUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String SERIAL_NUMBER = "C02TESTSERIAL";
    private static final String HARDWARE_UUID = "UUID-1";
    private static final String TOKEN = "test-registration-token";

    @Mock
    private DeviceLoginProfileService deviceLoginProfileService;

    @Mock
    private KeycloakRegistrarClient keycloakRegistrarClient;

    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final MacRegistrationToken registrationToken =
            new MacRegistrationToken(TOKEN, Instant.parse("2026-12-23T10:00:00Z"));
    private DeviceLoginProfileDeliveryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceLoginProfileDeliveryServiceImpl(deviceLoginProfileService, keycloakRegistrarClient,
                loggingService);
    }

    /** A Mac this run claimed, as read under its lock with the stored issuer. */
    private DeviceLoginProfileTargetProjection aClaimedMac() {
        DeviceLoginProfileTargetProjection target = mock(DeviceLoginProfileTargetProjection.class);
        when(target.getIssuer()).thenReturn(ISSUER);
        when(target.getSerialNumber()).thenReturn(SERIAL_NUMBER);
        when(target.getHardwareUuid()).thenReturn(HARDWARE_UUID);
        when(deviceLoginProfileService.claimMac(organizationId, deviceId)).thenReturn(Optional.of(target));
        return target;
    }

    @Nested
    @DisplayName("Delivering the login profile of a Mac")
    class DeliverLoginProfile {

        @Test
        @DisplayName("A claimed Mac gets a profile with the token issued for exactly this Mac of its organization")
        void claimedMac_getsAProfileWithItsOwnToken() {
            // Arrange
            // The Mac is claimed, and the login server issues a token for its organization, serial and UUID.
            DeviceLoginProfileTargetProjection target = aClaimedMac();
            when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, SERIAL_NUMBER,
                    HARDWARE_UUID)).thenReturn(registrationToken);

            // Act: the profile is delivered.
            boolean queued = service.deliverLoginProfile(organizationId, deviceId);

            // Assert: the profile is queued with that token, and the delivery says so.
            assertThat(queued).isTrue();
            verify(deviceLoginProfileService).queueLoginProfile(target, registrationToken);
        }

        @Test
        @DisplayName("The Mac is claimed before its token is asked for, and the profile is queued after it")
        void claimedMac_isClaimedBeforeTheTokenAndQueuedAfter() {
            // Arrange: the Mac is claimed and gets its token.
            DeviceLoginProfileTargetProjection target = aClaimedMac();
            when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, SERIAL_NUMBER,
                    HARDWARE_UUID)).thenReturn(registrationToken);

            // Act: the profile is delivered.
            service.deliverLoginProfile(organizationId, deviceId);

            // Assert: claim, token and queue happen in that order.
            InOrder deliveryOrder = inOrder(deviceLoginProfileService, keycloakRegistrarClient);
            deliveryOrder.verify(deviceLoginProfileService).claimMac(organizationId, deviceId);
            deliveryOrder.verify(keycloakRegistrarClient).requestRegistrationToken(organizationId, ISSUER,
                    SERIAL_NUMBER, HARDWARE_UUID);
            deliveryOrder.verify(deviceLoginProfileService).queueLoginProfile(target, registrationToken);
        }

        @Test
        @DisplayName("A Mac that needs nothing, or that another run claimed, causes no call to the login server")
        void unclaimedMac_asksForNoToken() {
            // Arrange: the claim finds nothing to do.
            when(deviceLoginProfileService.claimMac(organizationId, deviceId)).thenReturn(Optional.empty());

            // Act: the profile is delivered.
            boolean queued = service.deliverLoginProfile(organizationId, deviceId);

            // Assert: nothing is queued and no token is asked for.
            assertThat(queued).isFalse();
            verifyNoInteractions(keycloakRegistrarClient);
            verify(deviceLoginProfileService, never()).queueLoginProfile(any(), any());
        }

        @Test
        @DisplayName("Without a token no profile is queued and the failure reaches the caller")
        void loginServerGivesNoToken_queuesNothingAndFails() {
            // Arrange: the Mac is claimed, and the login server cannot be reached.
            aClaimedMac();
            when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, SERIAL_NUMBER,
                    HARDWARE_UUID))
                    .thenThrow(new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE));

            // Act and Assert: the delivery fails with the login server's error, and nothing is queued.
            assertThatThrownBy(() -> service.deliverLoginProfile(organizationId, deviceId))
                    .isInstanceOf(BadGatewayException.class);
            verify(deviceLoginProfileService, never()).queueLoginProfile(any(), any());
        }

        @Test
        @DisplayName("A profile the queue refuses reaches the caller as a failure")
        void queueRefusesTheProfile_failureReachesTheCaller() {
            // Arrange: the Mac gets its token, and the queue refuses the profile because the claim is stale.
            DeviceLoginProfileTargetProjection target = aClaimedMac();
            when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, SERIAL_NUMBER,
                    HARDWARE_UUID)).thenReturn(registrationToken);
            when(deviceLoginProfileService.queueLoginProfile(target, registrationToken)).thenThrow(
                    new InternalServerErrorException(ExceptionDomainDeviceError.INT_DEVICE_LOGIN_PROFILE_NOT_CLAIMED));

            // Act and Assert: the delivery fails with the queue's error.
            assertThatThrownBy(() -> service.deliverLoginProfile(organizationId, deviceId))
                    .isInstanceOf(InternalServerErrorException.class);
        }

        // Security guard: the token lets one Mac join the organization's login, so it must never reach a log.
        @Test
        @DisplayName("The registration token never reaches a log line")
        void registrationToken_neverReachesALogLine() {
            // Arrange: the Mac is claimed and gets its token.
            aClaimedMac();
            when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, SERIAL_NUMBER,
                    HARDWARE_UUID)).thenReturn(registrationToken);

            // Act: the profile is delivered.
            service.deliverLoginProfile(organizationId, deviceId);

            // Assert: no argument of any logging call holds the token.
            for (Invocation loggingCall : Mockito.mockingDetails(loggingService).getInvocations()) {
                assertThat(Arrays.deepToString(loggingCall.getArguments())).doesNotContain(TOKEN);
            }
        }
    }
}
