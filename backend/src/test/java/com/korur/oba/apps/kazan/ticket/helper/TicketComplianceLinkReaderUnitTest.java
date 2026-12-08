package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;

/**
 * Purpose:
 * Pins that the links of a page of tickets and of all their sub-tickets are read in one call per linked domain.
 *
 * Bigger picture:
 * A ticket answer nests its sub-tickets, which show their own vulnerability and risk, so reading per ticket would
 * cost a query per row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the compliance links of tickets")
class TicketComplianceLinkReaderUnitTest {

    // The organization of every read in these tests.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the summaries of live vulnerabilities.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Answers the summaries of live risks.
    @Mock
    private ComplianceRiskQueryService riskQueryService;

    // The reader under test.
    private TicketComplianceLinkReader reader;

    @BeforeEach
    void setUp() {
        reader = new TicketComplianceLinkReader(vulnerabilityQueryService, riskQueryService);
    }

    private static Ticket aTicket(UUID vulnerabilityId, UUID riskId) {
        Ticket ticket = Ticket.builder().title("T").key("B-1").build();
        ticket.setId(UUID.randomUUID());
        ticket.setVulnerabilityId(vulnerabilityId);
        ticket.setRiskId(riskId);
        return ticket;
    }

    @SuppressWarnings("unchecked")
    private Collection<UUID> vulnerabilityIdsAsked() {
        ArgumentCaptor<Collection<UUID>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(vulnerabilityQueryService, times(1)).getSummariesByIds(eq(organizationId), captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Collection<UUID> riskIdsAsked() {
        ArgumentCaptor<Collection<UUID>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(riskQueryService, times(1)).getSummariesByIds(eq(organizationId), captor.capture());
        return captor.getValue();
    }

    @Nested
    @DisplayName("Reading the links of a set of tickets")
    class ReadLinks {

        @Test
        @DisplayName("Tickets and sub-tickets at every depth are read in one call per domain, each ID once")
        void ticketsWithSubTickets_readsEachDomainOnceWithEveryLinkedId() {
            // Arrange
            UUID rootVulnerability = UUID.randomUUID();
            UUID childVulnerability = UUID.randomUUID();
            UUID grandchildRisk = UUID.randomUUID();
            UUID sharedRisk = UUID.randomUUID();
            Ticket root = aTicket(rootVulnerability, sharedRisk);
            Ticket child = aTicket(childVulnerability, sharedRisk);
            Ticket grandchild = aTicket(null, grandchildRisk);
            root.getSubTickets().add(child);
            child.getSubTickets().add(grandchild);
            VulnerabilitySummaryResponse vulnerability = new VulnerabilitySummaryResponse(rootVulnerability, "KVE-01",
                    "Patch", VulnerabilitySeverity.HIGH, VulnerabilityStatus.OPEN);
            ComplianceRiskSummaryResponse risk = new ComplianceRiskSummaryResponse(sharedRisk, "KRSK-01", "Leak",
                    ComplianceRiskLevel.HIGH);
            when(vulnerabilityQueryService.getSummariesByIds(eq(organizationId), any()))
                    .thenReturn(Map.of(rootVulnerability, vulnerability));
            when(riskQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of(sharedRisk, risk));

            // Act: a page with one root ticket three levels deep is read.
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, List.of(root));

            // Assert
            // One vulnerability call asked for the root and child vulnerabilities.
            assertThat(vulnerabilityIdsAsked()).containsExactlyInAnyOrder(rootVulnerability, childVulnerability);
            // One risk call asked for the shared risk once and the grandchild risk.
            assertThat(riskIdsAsked()).containsExactlyInAnyOrder(sharedRisk, grandchildRisk);
            // The answer carries what the domains returned.
            assertThat(links.vulnerabilities()).containsEntry(rootVulnerability, vulnerability);
            assertThat(links.risks()).containsEntry(sharedRisk, risk);
        }

        @Test
        @DisplayName("Tickets without links ask both domains with no IDs")
        void ticketsWithoutLinks_asksWithEmptyIds() {
            // Arrange
            Ticket plain = aTicket(null, null);
            when(vulnerabilityQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of());
            when(riskQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of());

            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, List.of(plain));

            // Assert
            assertThat(vulnerabilityIdsAsked()).isEmpty();
            assertThat(riskIdsAsked()).isEmpty();
            assertThat(links.vulnerabilities()).isEmpty();
            assertThat(links.risks()).isEmpty();
        }

        @Test
        @DisplayName("A ticket listed twice is read once")
        void sameTicketTwice_readsItsIdsOnce() {
            // Arrange
            UUID vulnerabilityId = UUID.randomUUID();
            Ticket ticket = aTicket(vulnerabilityId, null);
            when(vulnerabilityQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of());
            when(riskQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of());

            // Act
            reader.readLinks(organizationId, List.of(ticket, ticket));

            // Assert
            assertThat(vulnerabilityIdsAsked()).containsExactly(vulnerabilityId);
        }
    }
}
