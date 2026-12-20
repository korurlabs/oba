package com.korur.oba.shrine.device.scheduler;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.service.DeviceAbmSyncService;

/**
 * Purpose:
 * Pins that the scheduled sync walks every syncable connection and that one failure stops no other.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Scheduling the Apple Business sync")
class DeviceAbmSyncSchedulerUnitTest {

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private DeviceAbmSyncService deviceAbmSyncService;

    @Mock
    private LoggingService loggingService;

    private DeviceAbmSyncScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new DeviceAbmSyncScheduler(appleConnectionQueryService, deviceAbmSyncService, loggingService);
    }

    @Nested
    @DisplayName("syncConnections")
    class SyncConnections {

        @Test
        @DisplayName("A connection that fails unexpectedly is logged and the next one is still synced")
        void failure_doesNotStopOthers() {
            // Arrange: two connections, the first fails.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            when(appleConnectionQueryService.listAbmSyncConnectionIds()).thenReturn(List.of(first, second));
            IllegalStateException failure = new IllegalStateException("database gone");
            doThrow(failure).when(deviceAbmSyncService).syncConnection(first);

            // Act: run the job.
            scheduler.syncConnections();

            // Assert: both tried, the failure logged with its stack trace.
            verify(deviceAbmSyncService).syncConnection(second);
            verify(loggingService).error(any(), any(), any(), eq(failure), eq(first));
        }

        @Test
        @DisplayName("Without a syncable connection nothing is synced")
        void noConnection_syncsNothing() {
            // Arrange: no connection has a usable token.
            when(appleConnectionQueryService.listAbmSyncConnectionIds()).thenReturn(List.of());

            // Act: run the job.
            scheduler.syncConnections();

            // Assert: no sync.
            verify(deviceAbmSyncService, never()).syncConnection(any());
        }
    }
}
