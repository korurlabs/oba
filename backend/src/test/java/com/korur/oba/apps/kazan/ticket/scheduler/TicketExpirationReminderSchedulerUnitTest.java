package com.korur.oba.apps.kazan.ticket.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the daily reminder run: every due ticket is reminded in its own call, one ticket that fails does not
 * stop the others, and the run carries one request id that is gone once it ends.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Running the daily expiration reminders")
class TicketExpirationReminderSchedulerUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:00:00Z");

    @Mock
    private TicketExpirationService ticketExpirationService;

    @Mock
    private LoggingService loggingService;

    private TicketExpirationReminderScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new TicketExpirationReminderScheduler(ticketExpirationService, Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
    }

    @Nested
    @DisplayName("remindDueTickets")
    class RemindDueTickets {

        @Test
        @DisplayName("One ticket that fails does not stop the tickets after it from being reminded")
        void oneTicketFails_theOthersAreStillReminded() {
            // Arrange
            UUID first = UUID.randomUUID();
            UUID failing = UUID.randomUUID();
            UUID last = UUID.randomUUID();
            RuntimeException failure = new IllegalStateException("outbox down");
            when(ticketExpirationService.findTicketIdsDueForReminder(NOW)).thenReturn(List.of(first, failing, last));
            when(ticketExpirationService.remindTicket(first, NOW)).thenReturn(2);
            when(ticketExpirationService.remindTicket(failing, NOW)).thenThrow(failure);
            when(ticketExpirationService.remindTicket(last, NOW)).thenReturn(1);

            // Act
            scheduler.remindDueTickets();

            // Assert: every due ticket was reminded once, including the one after the failure
            verify(ticketExpirationService).remindTicket(first, NOW);
            verify(ticketExpirationService).remindTicket(failing, NOW);
            verify(ticketExpirationService).remindTicket(last, NOW);
        }

        @Test
        @DisplayName("When the due tickets cannot be read, the run reminds nobody")
        void ticketsNotRead_remindsNobody() {
            // Arrange
            RuntimeException failure = new IllegalStateException("database down");
            when(ticketExpirationService.findTicketIdsDueForReminder(NOW)).thenThrow(failure);

            // Act
            scheduler.remindDueTickets();

            // Assert
            verify(ticketExpirationService, never()).remindTicket(any(), any());
        }

        @Test
        @DisplayName("The run carries one request id while it reminds, and leaves none behind on the thread")
        void run_carriesOneRequestIdAndClearsItAfter() {
            // Arrange
            // Each ticket records the request id it was reminded under.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            List<String> requestIdsSeen = new ArrayList<>();
            when(ticketExpirationService.findTicketIdsDueForReminder(NOW)).thenReturn(List.of(first, second));
            when(ticketExpirationService.remindTicket(any(), any())).thenAnswer(invocation -> {
                requestIdsSeen.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                return 1;
            });

            // Act
            scheduler.remindDueTickets();

            // Assert: both tickets saw the same id, and the thread holds none after the run.
            assertThat(requestIdsSeen).hasSize(2);
            assertThat(requestIdsSeen.get(0)).isNotBlank().isEqualTo(requestIdsSeen.get(1));
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }

        @Test
        @DisplayName("A run whose reading fails unexpectedly still leaves no request id behind on the thread")
        void unexpectedFailure_stillClearsTheRequestId() {
            // Arrange
            // An Error is not caught by the run, so it escapes the scheduler.
            when(ticketExpirationService.findTicketIdsDueForReminder(NOW)).thenThrow(new OutOfMemoryError("heap"));

            // Act
            assertThatThrownBy(() -> scheduler.remindDueTickets()).isInstanceOf(OutOfMemoryError.class);

            // Assert
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }
    }
}
