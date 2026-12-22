package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.client.KeycloakRegistrarClient;
import com.korur.oba.connect.keycloak.dto.MacRegistrationToken;
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The order of claiming a Mac, asking for its token and queueing its profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Delivering a login profile to one Mac")
class DeviceLoginProfileDeliveryServiceImplUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";

    @Mock
    private DeviceLoginProfileService deviceLoginProfileService;

    @Mock
    private KeycloakRegistrarClient keycloakRegistrarClient;

    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private DeviceLoginProfileDeliveryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceLoginProfileDeliveryServiceImpl(deviceLoginProfileService, keycloakRegistrarClient,
                loggingService);
    }

    private DeviceLoginProfileTargetProjection aClaimedMac() {
        DeviceLoginProfileTargetProjection target = mock(DeviceLoginProfileTargetProjection.class);
        when(target.getIssuer()).thenReturn(ISSUER);
        when(target.getSerialNumber()).thenReturn("C02TESTSERIAL");
        when(target.getHardwareUuid()).thenReturn("UUID-1");
        when(deviceLoginProfileService.claimMac(organizationId, deviceId)).thenReturn(Optional.of(target));
        return target;
    }

    @Test
    @DisplayName("A claimed Mac gets a profile with the token issued for exactly this Mac")
    void claimedMac_getsItsToken() {
        // Arrange: the Mac is claimed and the login server issues its token.
        DeviceLoginProfileTargetProjection target = aClaimedMac();
        MacRegistrationToken token = new MacRegistrationToken("test-token", Instant.parse("2026-12-23T10:00:00Z"));
        when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, "C02TESTSERIAL", "UUID-1"))
                .thenReturn(token);

        // Act: the profile is delivered.
        boolean queued = service.deliverLoginProfile(organizationId, deviceId);

        // Assert: the profile is queued with that token.
        assertThat(queued).isTrue();
        verify(deviceLoginProfileService).queueLoginProfile(target, token);
    }

    @Test
    @DisplayName("A Mac that needs nothing causes no call to the login server")
    void macWithoutNeed_asksForNoToken() {
        // Arrange: another run claimed the Mac.
        when(deviceLoginProfileService.claimMac(organizationId, deviceId)).thenReturn(Optional.empty());

        // Act and Assert
        assertThat(service.deliverLoginProfile(organizationId, deviceId)).isFalse();
        verifyNoInteractions(keycloakRegistrarClient);
    }

    @Test
    @DisplayName("Without a token no profile is queued and the failure reaches the caller")
    void loginServerDown_queuesNothing() {
        // Arrange: the login server gives no token.
        aClaimedMac();
        when(keycloakRegistrarClient.requestRegistrationToken(organizationId, ISSUER, "C02TESTSERIAL", "UUID-1"))
                .thenThrow(new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE));

        // Act and Assert
        assertThatThrownBy(() -> service.deliverLoginProfile(organizationId, deviceId))
                .isInstanceOf(BadGatewayException.class);
        verify(deviceLoginProfileService, never()).queueLoginProfile(any(), any());
    }
}
