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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins that the controls of a page of tickets and of all their sub-tickets are read in one
 * call, and only for a reader who may see compliance data.
 *
 * Bigger picture:
 * A ticket answer nests its sub-tickets, which show their own control, so reading per
 * ticket would cost a query per row. Guests may read tickets but not compliance data, so a
 * guest must never cause a compliance read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the compliance links of tickets")
class TicketComplianceLinkReaderUnitTest {

    // The organization of every read in these tests.
    private final UUID organizationId = UUID.randomUUID();

    // The user the answers are for.
    private final UUID readerId = UUID.randomUUID();

    // Answers the summaries of the organization's controls.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Answers the role of the reader in the organization.
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    // The reader under test.
    private TicketComplianceLinkReader reader;

    @BeforeEach
    void setUp() {
        reader = new TicketComplianceLinkReader(controlQueryService, organizationMemberQueryService);
    }

    private static Ticket aTicket(UUID controlId) {
        Ticket ticket = Ticket.builder().title("T").key("B-1").build();
        ticket.setId(UUID.randomUUID());
        ticket.setControlId(controlId);
        return ticket;
    }

    private void givenReaderHasRole(OrganizationMemberRole role) {
        OrganizationMember membership = OrganizationMember.builder().role(role).build();
        when(organizationMemberQueryService.findMember(organizationId, readerId)).thenReturn(Optional.of(membership));
    }

    @SuppressWarnings("unchecked")
    private Collection<UUID> controlIdsAsked() {
        ArgumentCaptor<Collection<UUID>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(controlQueryService, times(1)).getSummariesByIds(eq(organizationId), captor.capture());
        return captor.getValue();
    }

    private static ComplianceRequirementControlResponse aSummary(UUID controlId) {
        return new ComplianceRequirementControlResponse(controlId, "KCTL-01", "Backups", ComplianceControlOutcome.PASS);
    }

    @Nested
    @DisplayName("Reading the links of a set of tickets")
    class ReadLinks {

        @Test
        @DisplayName("Tickets and sub-tickets at every depth are read in one call, each control ID once")
        void ticketsWithSubTickets_readsOnceWithEveryLinkedId() {
            // Arrange
            UUID rootControl = UUID.randomUUID();
            UUID grandchildControl = UUID.randomUUID();
            Ticket root = aTicket(rootControl);
            Ticket child = aTicket(rootControl);
            Ticket grandchild = aTicket(grandchildControl);
            root.getSubTickets().add(child);
            child.getSubTickets().add(grandchild);
            givenReaderHasRole(OrganizationMemberRole.MEMBER);
            ComplianceRequirementControlResponse summary = aSummary(rootControl);
            when(controlQueryService.getSummariesByIds(eq(organizationId), any()))
                    .thenReturn(Map.of(rootControl, summary));

            // Act: a page with one root ticket three levels deep is read.
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, readerId, List.of(root));

            // Assert
            // One call asked for the shared control once and the grandchild control.
            assertThat(controlIdsAsked()).containsExactlyInAnyOrder(rootControl, grandchildControl);
            // The answer carries what the compliance domain returned.
            assertThat(links.controls()).containsEntry(rootControl, summary);
        }

        @Test
        @DisplayName("Tickets without a control ask with no IDs")
        void ticketsWithoutControl_asksWithEmptyIds() {
            // Arrange
            givenReaderHasRole(OrganizationMemberRole.MEMBER);
            when(controlQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of());

            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, readerId, List.of(aTicket(null)));

            // Assert
            assertThat(controlIdsAsked()).isEmpty();
            assertThat(links.controls()).isEmpty();
        }

        @Test
        @DisplayName("A ticket listed twice is read once")
        void sameTicketTwice_readsItsIdOnce() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            Ticket ticket = aTicket(controlId);
            givenReaderHasRole(OrganizationMemberRole.MEMBER);
            when(controlQueryService.getSummariesByIds(eq(organizationId), any())).thenReturn(Map.of());

            // Act
            reader.readLinks(organizationId, readerId, List.of(ticket, ticket));

            // Assert
            assertThat(controlIdsAsked()).containsExactly(controlId);
        }

        @Test
        @DisplayName("An admin reads the control summaries")
        void admin_readsSummaries() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            givenReaderHasRole(OrganizationMemberRole.ADMIN);
            when(controlQueryService.getSummariesByIds(eq(organizationId), any()))
                    .thenReturn(Map.of(controlId, aSummary(controlId)));

            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, readerId,
                    List.of(aTicket(controlId)));

            // Assert
            assertThat(links.controls()).containsKey(controlId);
        }

        @Test
        @DisplayName("An owner reads the control summaries")
        void owner_readsSummaries() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            givenReaderHasRole(OrganizationMemberRole.OWNER);
            when(controlQueryService.getSummariesByIds(eq(organizationId), any()))
                    .thenReturn(Map.of(controlId, aSummary(controlId)));

            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, readerId,
                    List.of(aTicket(controlId)));

            // Assert
            assertThat(links.controls()).containsKey(controlId);
        }

        @Test
        @DisplayName("A guest gets no summaries and the compliance domain is never asked")
        void guest_getsNoSummariesAndComplianceIsNotCalled() {
            // Arrange
            givenReaderHasRole(OrganizationMemberRole.GUEST);

            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, readerId,
                    List.of(aTicket(UUID.randomUUID())));

            // Assert
            assertThat(links.controls()).isEmpty();
            verifyNoInteractions(controlQueryService);
        }

        @Test
        @DisplayName("A reader without a membership gets no summaries and the compliance domain is never asked")
        void noMembership_getsNoSummariesAndComplianceIsNotCalled() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, readerId)).thenReturn(Optional.empty());

            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, readerId,
                    List.of(aTicket(UUID.randomUUID())));

            // Assert
            assertThat(links.controls()).isEmpty();
            verifyNoInteractions(controlQueryService);
        }

        @Test
        @DisplayName("An answer for no user gets no summaries and nothing is asked")
        void nullReader_getsNoSummariesAndNothingIsAsked() {
            // Act
            TicketComplianceLinksInternal links = reader.readLinks(organizationId, null,
                    List.of(aTicket(UUID.randomUUID())));

            // Assert
            assertThat(links.controls()).isEmpty();
            verifyNoInteractions(controlQueryService, organizationMemberQueryService);
        }
    }
}
