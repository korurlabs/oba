package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.ArrayList;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Unit tests of the rollout that sends each Mac its login profile.
 *
 * Bigger picture:
 * One batch per run, each Mac under its own organization, and one broken Mac never stops the rest.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The login profile rollout")
class UlakLoginProfileSchedulerUnitTest {

    // The batch of one run.
    private static final int BATCH_SIZE = 50;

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

    /** A Mac of its own organization that needs a login profile. */
    private static DeviceLoginProfileTargetProjection aMac() {
        DeviceLoginProfileTargetProjection mac = mock(DeviceLoginProfileTargetProjection.class);
        when(mac.getOrganizationId()).thenReturn(UUID.randomUUID());
        when(mac.getDeviceId()).thenReturn(UUID.randomUUID());
        return mac;
    }

    @Nested
    @DisplayName("Sending the login profiles of one batch of Macs")
    class DeliverLoginProfiles {

        @Test
        @DisplayName("Every listed Mac is delivered to under its own organization")
        void listedMacs_eachDeliveredUnderItsOrganization() {
            // Arrange: two Macs of different organizations need a profile.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: each Mac is delivered to with its own organization.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId());
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac another run claimed since it was listed does not stop the rest of the batch")
        void macClaimedElsewhere_othersStillDelivered() {
            // Arrange: an overlapping run claimed the first Mac after this run listed it.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId())).thenReturn(false);

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac the login server gives no token does not stop the rest of the batch")
        void loginServerFailsForOneMac_othersStillDelivered() {
            // Arrange: the login server cannot be reached for the first Mac.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId()))
                    .thenThrow(new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("An unexpected failure on one Mac does not stop the rest of the batch")
        void unexpectedFailure_othersStillDelivered() {
            // Arrange: delivering to the first Mac fails unexpectedly.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId())).thenThrow(new IllegalStateException("database unavailable"));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A failed read delivers nothing and the run ends without an exception")
        void failedRead_deliversNothing() {
            // Arrange: the read of the Macs fails.
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenThrow(new IllegalStateException("database unavailable"));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: no Mac is delivered to.
            verifyNoInteractions(deviceLoginProfileDeliveryService);
        }

        @Test
        @DisplayName("The run carries one request id while it delivers, and leaves none behind on the thread")
        void run_carriesOneRequestIdAndClearsItAfter() {
            // Arrange: two Macs need a profile, and each records the request id it was delivered under.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            List<String> requestIdsSeen = new ArrayList<>();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(any(), any())).thenAnswer(invocation -> {
                requestIdsSeen.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                return true;
            });

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: both Macs saw the same id, and the thread holds none after the run.
            assertThat(requestIdsSeen).hasSize(2);
            assertThat(requestIdsSeen.get(0)).isNotBlank().isEqualTo(requestIdsSeen.get(1));
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }
    }
}
