package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.scheduler.UlakDeviceInventorySchedulerLogConstant;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;

/**
 * Purpose:
 * Pins the hourly inventory run: it asks for one bounded batch of Macs not asked within a day, queues
 * each in its own call and survives one Mac's failure.
 *
 * Bigger picture:
 * A run that stopped at the first broken device, or asked every Mac every hour, would leave Kazan's
 * device rule on stale state or flood the queue of every Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The hourly device inventory run")
class UlakDeviceInventorySchedulerUnitTest {

    // The moment the run starts.
    private static final Instant NOW = Instant.parse("2026-12-20T10:20:00Z");

    // Lists the due enrollments.
    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    // Queues each Mac's commands.
    @Mock
    private DeviceInventoryService deviceInventoryService;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The scheduler under test.
    private UlakDeviceInventoryScheduler scheduler;

    /**
     * Purpose:
     * Builds the scheduler with a fixed clock.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        scheduler = new UlakDeviceInventoryScheduler(deviceEnrollmentQueryService, deviceInventoryService,
                loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * Purpose:
     * A due enrollment of a new organization and Mac.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the enrollment
     */
    private static DeviceEnrollment aDueEnrollment() {
        return DeviceEnrollment.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                .deviceId(UUID.randomUUID()).build();
    }

    /**
     * Purpose:
     * One run of the scheduler.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("queueDueInventory")
    class QueueDueInventory {

        /**
         * Purpose:
         * The run asks for one batch of Macs not asked within the last day.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A run asks for at most 200 Macs not asked within the last 24 hours and queues nothing when none")
        void noneDue_queuesNothing() {
            // Arrange
            when(deviceEnrollmentQueryService.listDueForInventory(any(), eq(200))).thenReturn(List.of());

            // Act
            scheduler.queueDueInventory();

            // Assert
            verify(deviceEnrollmentQueryService).listDueForInventory(Instant.parse("2026-12-19T10:20:00Z"), 200);
            verifyNoInteractions(deviceInventoryService);
        }

        /**
         * Purpose:
         * One Mac's failure is logged and the next Mac is still asked.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("One Mac that fails is logged as an error and the next Mac is still asked")
        void oneMacFails_nextMacIsStillAsked() {
            // Arrange
            DeviceEnrollment broken = aDueEnrollment();
            DeviceEnrollment healthy = aDueEnrollment();
            when(deviceEnrollmentQueryService.listDueForInventory(any(), eq(200)))
                    .thenReturn(List.of(broken, healthy));
            IllegalStateException failure = new IllegalStateException("store unavailable");
            when(deviceInventoryService.queueInventory(broken.getOrganizationId(), broken.getDeviceId()))
                    .thenThrow(failure);
            when(deviceInventoryService.queueInventory(healthy.getOrganizationId(), healthy.getDeviceId()))
                    .thenReturn(2);

            // Act
            scheduler.queueDueInventory();

            // Assert
            verify(deviceInventoryService).queueInventory(healthy.getOrganizationId(), healthy.getDeviceId());
            verify(loggingService).error(any(), any(),
                    eq(UlakDeviceInventorySchedulerLogConstant.INVENTORY_DEVICE_FAILED), eq(failure),
                    eq(broken.getDeviceId()));
            verify(loggingService).info(any(), any(),
                    eq(UlakDeviceInventorySchedulerLogConstant.INVENTORY_RUN_COMPLETED), eq(2), eq(2), eq(1));
        }
    }
}
