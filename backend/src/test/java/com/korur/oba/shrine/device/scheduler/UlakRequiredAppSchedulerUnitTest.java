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
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.projection.DevicePackageTargetProjection;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.service.DevicePackageQueryService;
import com.korur.oba.shrine.device.service.DevicePackageService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * The rollout that queues the required apps on every enrolled Mac that misses one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The required app rollout")
class UlakRequiredAppSchedulerUnitTest {

    // The run happens at this time, so the cutoff of a day's retry is one day earlier.
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant ONE_DAY_AGO = Instant.parse("2026-12-21T10:00:00Z");

    @Mock
    private DevicePackageQueryService devicePackageQueryService;

    @Mock
    private DevicePackageService devicePackageService;

    @Mock
    private LoggingService loggingService;

    private UlakRequiredAppScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new UlakRequiredAppScheduler(devicePackageQueryService, devicePackageService, loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static DevicePackageTargetProjection aMac() {
        DevicePackageTargetProjection mac = mock(DevicePackageTargetProjection.class);
        when(mac.getOrganizationId()).thenReturn(UUID.randomUUID());
        when(mac.getDeviceId()).thenReturn(UUID.randomUUID());
        when(mac.getPackageId()).thenReturn(UUID.randomUUID());
        return mac;
    }

    @Nested
    @DisplayName("Installing the required apps on the enrolled Macs")
    class InstallRequiredApps {

        @Test
        @DisplayName("Every Mac that misses a required app gets the install of its organization's package")
        void macsMissingAnApp_eachGetsTheInstall() {
            // Arrange: two Macs of different organizations still miss a required app.
            DevicePackageTargetProjection first = aMac();
            DevicePackageTargetProjection second = aMac();
            when(devicePackageQueryService.listMacsMissingRequiredApps(ONE_DAY_AGO, 200))
                    .thenReturn(List.of(first, second));

            // Act: the rollout runs.
            scheduler.installRequiredApps();

            // Assert: each Mac is queued with its own organization's package, judged by the cutoff of the run.
            verify(devicePackageService).installMissingRequiredApp(first.getOrganizationId(), first.getDeviceId(),
                    first.getPackageId(), ONE_DAY_AGO);
            verify(devicePackageService).installMissingRequiredApp(second.getOrganizationId(), second.getDeviceId(),
                    second.getPackageId(), ONE_DAY_AGO);
        }

        @Test
        @DisplayName("A Mac another run queued since it was listed does not stop the rest of the batch")
        void macAlreadyQueued_othersStillQueued() {
            // Arrange: an overlapping run queued the first Mac after this run listed it.
            DevicePackageTargetProjection first = aMac();
            DevicePackageTargetProjection second = aMac();
            when(devicePackageQueryService.listMacsMissingRequiredApps(ONE_DAY_AGO, 200))
                    .thenReturn(List.of(first, second));
            when(devicePackageService.installMissingRequiredApp(first.getOrganizationId(), first.getDeviceId(),
                    first.getPackageId(), ONE_DAY_AGO)).thenReturn(false);

            // Act: the rollout runs.
            scheduler.installRequiredApps();

            // Assert: the second Mac is still asked for.
            verify(devicePackageService).installMissingRequiredApp(second.getOrganizationId(), second.getDeviceId(),
                    second.getPackageId(), ONE_DAY_AGO);
        }

        @Test
        @DisplayName("A Mac refused by the queue does not stop the rest of the batch")
        void refusedMac_othersStillQueued() {
            // Arrange: the first Mac lost its enrollment since it was listed.
            DevicePackageTargetProjection first = aMac();
            DevicePackageTargetProjection second = aMac();
            when(devicePackageQueryService.listMacsMissingRequiredApps(ONE_DAY_AGO, 200))
                    .thenReturn(List.of(first, second));
            when(devicePackageService.installMissingRequiredApp(first.getOrganizationId(), first.getDeviceId(),
                    first.getPackageId(), ONE_DAY_AGO))
                    .thenThrow(new ConflictException(ExceptionDomainDeviceError.STA_DEVICE_NOT_ENROLLED));

            // Act: the rollout runs.
            scheduler.installRequiredApps();

            // Assert: the second Mac is still queued.
            verify(devicePackageService).installMissingRequiredApp(second.getOrganizationId(), second.getDeviceId(),
                    second.getPackageId(), ONE_DAY_AGO);
        }

        @Test
        @DisplayName("An unexpected failure on one Mac does not stop the rest of the batch")
        void unexpectedFailure_othersStillQueued() {
            // Arrange: queueing the first Mac fails unexpectedly.
            DevicePackageTargetProjection first = aMac();
            DevicePackageTargetProjection second = aMac();
            when(devicePackageQueryService.listMacsMissingRequiredApps(ONE_DAY_AGO, 200))
                    .thenReturn(List.of(first, second));
            when(devicePackageService.installMissingRequiredApp(first.getOrganizationId(), first.getDeviceId(),
                    first.getPackageId(), ONE_DAY_AGO))
                    .thenThrow(new IllegalStateException("database unavailable"));

            // Act: the rollout runs.
            scheduler.installRequiredApps();

            // Assert: the second Mac is still queued.
            verify(devicePackageService).installMissingRequiredApp(second.getOrganizationId(), second.getDeviceId(),
                    second.getPackageId(), ONE_DAY_AGO);
        }

        @Test
        @DisplayName("A failed read queues nothing and the run ends without an exception")
        void failedRead_queuesNothing() {
            // Arrange: the read of the Macs fails.
            when(devicePackageQueryService.listMacsMissingRequiredApps(ONE_DAY_AGO, 200))
                    .thenThrow(new IllegalStateException("database unavailable"));

            // Act: the rollout runs.
            scheduler.installRequiredApps();

            // Assert: nothing is queued.
            verify(devicePackageService, never()).installMissingRequiredApp(any(), any(), any(), any());
        }

        @Test
        @DisplayName("The run carries one request id while it queues, and leaves none behind on the thread")
        void run_carriesOneRequestIdAndClearsItAfter() {
            // Arrange: two Macs still miss a required app, and each records the request id it was queued under.
            DevicePackageTargetProjection first = aMac();
            DevicePackageTargetProjection second = aMac();
            List<String> requestIdsSeen = new ArrayList<>();
            when(devicePackageQueryService.listMacsMissingRequiredApps(ONE_DAY_AGO, 200))
                    .thenReturn(List.of(first, second));
            when(devicePackageService.installMissingRequiredApp(any(), any(), any(), any())).thenAnswer(invocation -> {
                requestIdsSeen.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                return true;
            });

            // Act: the rollout runs.
            scheduler.installRequiredApps();

            // Assert: both Macs saw the same id, and the thread holds none after the run.
            assertThat(requestIdsSeen).hasSize(2);
            assertThat(requestIdsSeen.get(0)).isNotBlank().isEqualTo(requestIdsSeen.get(1));
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }
    }
}
