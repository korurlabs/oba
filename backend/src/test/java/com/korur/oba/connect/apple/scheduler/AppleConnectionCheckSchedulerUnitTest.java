package com.korur.oba.connect.apple.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.service.AppleConnectionCheckService;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins that the daily run checks every connection on its own, so one failing connection never stops the
 * others.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Checking the Apple connections once a day")
class AppleConnectionCheckSchedulerUnitTest {

    private final AppleConnectionQueryService queryService = mock(AppleConnectionQueryService.class);
    private final AppleConnectionCheckService checkService = mock(AppleConnectionCheckService.class);
    private final AppleConnectionCheckScheduler scheduler =
            new AppleConnectionCheckScheduler(queryService, checkService, mock(LoggingService.class));

    @Nested
    @DisplayName("checkConnections")
    class CheckConnections {

        @Test
        @DisplayName("A connection whose check fails does not stop the check of the next one")
        void oneConnectionFails_stillChecksTheOthers() {
            // Arrange: two connections, the first one's check fails.
            UUID failing = UUID.randomUUID();
            UUID next = UUID.randomUUID();
            when(queryService.listConnectionIds()).thenReturn(List.of(failing, next));
            doThrow(new IllegalStateException("database down")).when(checkService).checkConnection(failing);

            // Act: the daily run.
            scheduler.checkConnections();

            // Assert: both were checked.
            verify(checkService).checkConnection(failing);
            verify(checkService).checkConnection(next);
        }

        @Test
        @DisplayName("Without a connection nothing is checked")
        void noConnection_checksNothing() {
            // Arrange: no organization has a connection.
            when(queryService.listConnectionIds()).thenReturn(List.of());

            // Act: the daily run.
            scheduler.checkConnections();

            // Assert: no check.
            verify(checkService, never()).checkConnection(any());
        }
    }
}
