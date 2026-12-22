package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.service.DeviceLoginProfileDeliveryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The rollout that sends each Mac its login profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The login profile rollout")
class UlakLoginProfileSchedulerUnitTest {

    @Mock
    private DeviceLoginProfileQueryService deviceLoginProfileQueryService;

    @Mock
    private DeviceLoginProfileDeliveryService deviceLoginProfileDeliveryService;

    @Mock
    private LoggingService loggingService;

    private UlakLoginProfileScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new UlakLoginProfileScheduler(deviceLoginProfileQueryService, deviceLoginProfileDeliveryService,
                loggingService);
    }

    private static DeviceLoginProfileTargetProjection aMac() {
        DeviceLoginProfileTargetProjection mac = mock(DeviceLoginProfileTargetProjection.class);
        when(mac.getOrganizationId()).thenReturn(UUID.randomUUID());
        when(mac.getDeviceId()).thenReturn(UUID.randomUUID());
        return mac;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("A Mac that fails, as expected or not, does not stop the next one")
    void failingMac_othersStillServed(boolean expectedFailure) {
        // Arrange: the first Mac fails.
        DeviceLoginProfileTargetProjection first = aMac();
        DeviceLoginProfileTargetProjection second = aMac();
        RuntimeException failure = new IllegalStateException("database unavailable");
        if (expectedFailure) {
            failure = new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE);
        }
        when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(50)).thenReturn(List.of(first, second));
        when(deviceLoginProfileDeliveryService.deliverLoginProfile(any(), any())).thenReturn(true);
        when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(), first.getDeviceId()))
                .thenThrow(failure);

        // Act: the rollout runs.
        scheduler.deliverLoginProfiles();

        // Assert: the second Mac is served, and one of each is counted.
        verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                second.getDeviceId());
        verify(loggingService).info(any(), any(),
                eq("Login profile rollout completed: listed={}, queued={}, skipped={}, failed={}"), eq(2), eq(1),
                eq(0), eq(1));
        assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
    }

    @Test
    @DisplayName("When the Macs cannot be read, nothing is sent and the run ends")
    void unreadableList_sendsNothing() {
        // Arrange: the read fails.
        when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(50))
                .thenThrow(new IllegalStateException("database unavailable"));

        // Act: the rollout runs.
        scheduler.deliverLoginProfiles();

        // Assert: no Mac is asked for.
        verifyNoInteractions(deviceLoginProfileDeliveryService);
    }
}
