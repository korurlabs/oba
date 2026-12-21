package com.korur.oba.apps.kazan.ticket.scheduler;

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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.scheduler.TicketExpirationReminderSchedulerLogConstant;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the daily reminder run: every due ticket is reminded in its own call, and one ticket that fails stops
 * neither the others nor the run's summary.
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
        @DisplayName("One ticket that fails is logged and the tickets after it are still reminded")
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

            // Assert: the last ticket was reminded, the failure logged, and the summary counts three emails and one
            // failure
            verify(ticketExpirationService).remindTicket(last, NOW);
            verify(loggingService).error(any(), eq(LogLayer.SCHEDULER),
                    eq(TicketExpirationReminderSchedulerLogConstant.TICKET_FAILED), eq(failure), eq(failing));
            verify(loggingService).info(any(), eq(LogLayer.SCHEDULER),
                    eq(TicketExpirationReminderSchedulerLogConstant.RUN_COMPLETED), eq(3), eq(3), eq(1));
        }

        @Test
        @DisplayName("When the due tickets cannot be read, the run logs it and reminds nobody")
        void ticketsNotRead_remindsNobody() {
            // Arrange
            RuntimeException failure = new IllegalStateException("database down");
            when(ticketExpirationService.findTicketIdsDueForReminder(NOW)).thenThrow(failure);

            // Act
            scheduler.remindDueTickets();

            // Assert
            verify(ticketExpirationService, never()).remindTicket(any(), any());
            verify(loggingService).error(any(), eq(LogLayer.SCHEDULER),
                    eq(TicketExpirationReminderSchedulerLogConstant.TICKETS_NOT_READ), eq(failure), eq(NOW));
        }
    }
}
