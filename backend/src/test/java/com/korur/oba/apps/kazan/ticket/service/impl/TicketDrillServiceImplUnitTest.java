package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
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
    private static final LocalDate COMPLETION_DAY = LocalDate.of(2026, 12, 8);

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketService ticketService;

    @Mock
    private ComplianceEvidenceQueryService complianceEvidenceQueryService;

    @Mock
    private ComplianceEvidenceService complianceEvidenceService;

    @Mock
    private LoggingService loggingService;

    private TicketDrillServiceImpl ticketDrillService;

    @BeforeEach
    void setUp() {
        ticketDrillService = new TicketDrillServiceImpl(ticketQueryService, ticketService,
                complianceEvidenceQueryService, complianceEvidenceService, CLOCK, loggingService);
    }

    @Nested
    @DisplayName("Completing a ticket that reached DONE")
    class CompleteDrillTicket {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID actorId = UUID.randomUUID();

        private ComplianceControl control;

        @BeforeEach
        void setUpFixtures() {
            control = ComplianceControl.builder().key("KCTL-52").name("Backups restore").build();
            control.setId(UUID.randomUUID());
        }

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
            ticket.getControls().add(control);
            when(ticketQueryService.getEntityById(ticket.getId())).thenReturn(ticket);
            return ticket;
        }

        @Test
        @DisplayName("A ticket that is no drill records no evidence and opens no next ticket")
        void ticketWithoutDrill_writesNothing() {
            // Arrange: a bug that reached DONE.
            Ticket bug = Ticket.builder().key("OPS-3").title("Broken").type(TicketType.BUG)
                    .status(TicketStatus.DONE).build();
            bug.setId(UUID.randomUUID());
            when(ticketQueryService.getEntityById(bug.getId())).thenReturn(bug);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, bug.getId(), actorId);

            // Assert: nothing is asked or written in compliance, and no successor is looked up or opened.
            verifyNoInteractions(complianceEvidenceQueryService, complianceEvidenceService, ticketService);
            verify(ticketQueryService, never()).hasLiveDrillSuccessor(any());
        }

        @Test
        @DisplayName("A recurring drill records evidence on its controls, collected by the actor on the UTC day and "
                + "valid until the next due day, and opens the next ticket due at the start of that day in UTC")
        void recurringDrill_recordsEvidenceAndOpensTheNextTicket() {
            // Arrange: a six-month drill without evidence and without a successor.
            Ticket ticket = aDoneDrillTicket(6);
            when(complianceEvidenceQueryService.existsTicketEvidence(organizationId, ticket.getId()))
                    .thenReturn(false);
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(false);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: one evidence item on the control, valid for six months from the UTC completion day.
            verify(complianceEvidenceService).createDrillEvidence(organizationId, ticket.getId(), actorId,
                    "Drill OPS-7: Restore the database backup", COMPLETION_DAY, LocalDate.of(2027, 6, 8),
                    Set.of(control.getId()));
            // Assert: the next ticket is due at midnight UTC of the next due day.
            verify(ticketService).openNextDrillTicket(organizationId, ticket.getId(),
                    Instant.parse("2027-06-08T00:00:00Z"));
        }

        @Test
        @DisplayName("A one-off drill records evidence without an end of validity and opens no next ticket")
        void oneOffDrill_recordsOpenEndedEvidenceOnly() {
            // Arrange: a drill without an interval.
            Ticket ticket = aDoneDrillTicket(null);
            when(complianceEvidenceQueryService.existsTicketEvidence(organizationId, ticket.getId()))
                    .thenReturn(false);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: the evidence has no validUntil, and no successor is looked up or opened.
            verify(complianceEvidenceService).createDrillEvidence(eq(organizationId), eq(ticket.getId()),
                    eq(actorId), anyString(), eq(COMPLETION_DAY), isNull(), eq(Set.of(control.getId())));
            verify(ticketQueryService, never()).hasLiveDrillSuccessor(any());
            verifyNoInteractions(ticketService);
        }

        @Test
        @DisplayName("A drill that proves no control records no evidence but still opens its next ticket")
        void drillWithoutControls_recordsNoEvidence() {
            // Arrange: a recurring drill whose controls were all unlinked.
            Ticket ticket = aDoneDrillTicket(3);
            ticket.getControls().clear();
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(false);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: no evidence lookup or write; the series goes on.
            verifyNoInteractions(complianceEvidenceQueryService, complianceEvidenceService);
            verify(ticketService).openNextDrillTicket(organizationId, ticket.getId(),
                    Instant.parse("2027-03-08T00:00:00Z"));
        }

        @Test
        @DisplayName("A drill ticket that already has TICKET evidence gets no second item")
        void existingEvidence_recordsNoSecondItem() {
            // Arrange: the ticket was reopened and closed again; its evidence is still there.
            Ticket ticket = aDoneDrillTicket(6);
            when(complianceEvidenceQueryService.existsTicketEvidence(organizationId, ticket.getId()))
                    .thenReturn(true);
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(true);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert
            verifyNoInteractions(complianceEvidenceService);
        }

        @Test
        @DisplayName("A drill ticket that already has a live next ticket opens no second one")
        void existingSuccessor_opensNoSecondTicket() {
            // Arrange: a person reopened and closed the ticket after its successor was opened.
            Ticket ticket = aDoneDrillTicket(6);
            when(complianceEvidenceQueryService.existsTicketEvidence(organizationId, ticket.getId()))
                    .thenReturn(true);
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(true);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert
            verifyNoInteractions(ticketService);
        }

        @Test
        @DisplayName("The evidence title is cut to the evidence title limit of 255 characters")
        void longTicketTitle_isCutToTheEvidenceTitleLimit() {
            // Arrange: a ticket title that alone fills the limit.
            Ticket ticket = aDoneDrillTicket(null);
            ticket.setTitle("x".repeat(255));
            lenient().when(complianceEvidenceQueryService.existsTicketEvidence(organizationId, ticket.getId()))
                    .thenReturn(false);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: the title keeps the ticket key and stops at the limit.
            String expectedTitle = ("Drill OPS-7: " + "x".repeat(255)).substring(0, 255);
            verify(complianceEvidenceService).createDrillEvidence(organizationId, ticket.getId(), actorId,
                    expectedTitle, COMPLETION_DAY, null, Set.of(control.getId()));
        }
    }
}
