package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class TicketDrillServiceImplUnitTest {

    // 23:30 in Amsterdam on 8 December is already 9 December there, but still 8 December in UTC.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T23:30:00Z"),
            ZoneId.of("Europe/Amsterdam"));

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketService ticketService;

    @Mock
    private LoggingService loggingService;

    private TicketDrillServiceImpl ticketDrillService;

    @BeforeEach
    void setUp() {
        ticketDrillService = new TicketDrillServiceImpl(ticketQueryService, ticketService, CLOCK, loggingService);
    }

    @Nested
    @DisplayName("Completing a ticket that reached DONE")
    class CompleteDrillTicket {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID actorId = UUID.randomUUID();

        private Ticket aDoneDrillTicket(Integer intervalMonths) {
            Ticket ticket = Ticket.builder()
                    .key("OPS-7")
                    .title("Restore the database backup")
                    .type(TicketType.DRILL)
                    .status(TicketStatus.DONE)
                    .drill(TicketDrill.builder().type(TicketDrillType.BACKUP_RESTORE).playbookId(UUID.randomUUID())
                            .intervalMonths(intervalMonths).build())
                    .build();
            ticket.setId(UUID.randomUUID());
            when(ticketQueryService.getEntityById(ticket.getId())).thenReturn(ticket);
            return ticket;
        }

        @Test
        @DisplayName("A ticket that is no drill opens no next ticket")
        void ticketWithoutDrill_opensNothing() {
            // Arrange: a bug that reached DONE.
            Ticket bug = Ticket.builder().key("OPS-3").title("Broken").type(TicketType.BUG)
                    .status(TicketStatus.DONE).build();
            bug.setId(UUID.randomUUID());
            when(ticketQueryService.getEntityById(bug.getId())).thenReturn(bug);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, bug.getId(), actorId);

            // Assert: no successor is looked up or opened.
            verifyNoInteractions(ticketService);
            verify(ticketQueryService, never()).hasLiveDrillSuccessor(any());
        }

        @Test
        @DisplayName("A recurring drill opens the next ticket due at the start of the UTC completion day plus the "
                + "interval")
        void recurringDrill_opensTheNextTicket() {
            // Arrange: a six-month drill without a successor.
            Ticket ticket = aDoneDrillTicket(6);
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(false);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: the next ticket is due at midnight UTC six months after the UTC completion day.
            verify(ticketService).openNextDrillTicket(organizationId, ticket.getId(),
                    Instant.parse("2027-06-08T00:00:00Z"));
        }

        @Test
        @DisplayName("A one-off drill opens no next ticket")
        void oneOffDrill_opensNothing() {
            // Arrange: a drill without an interval.
            Ticket ticket = aDoneDrillTicket(null);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: no successor is looked up or opened.
            verify(ticketQueryService, never()).hasLiveDrillSuccessor(any());
            verifyNoInteractions(ticketService);
        }

        @Test
        @DisplayName("A drill ticket that already has a live next ticket opens no second one")
        void existingSuccessor_opensNoSecondTicket() {
            // Arrange: a person reopened and closed the ticket after its successor was opened.
            Ticket ticket = aDoneDrillTicket(6);
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(true);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert
            verifyNoInteractions(ticketService);
        }
    }
}
