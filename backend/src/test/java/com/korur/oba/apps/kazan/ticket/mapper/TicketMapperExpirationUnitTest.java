package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

// 2. Third-party
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.mapper.BoardMapper;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.label.mapper.LabelMapper;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketListResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;
import com.korur.oba.apps.kazan.ticket.helper.TicketSeriesReader;
import com.korur.oba.connect.azure.service.BlobUrlRewriterMapper;
import com.korur.oba.shrine.agent.service.AgentTicketRunReader;

@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping the expiration details of a ticket")
class TicketMapperExpirationUnitTest {

    private static final Instant EXPIRES_AT = Instant.parse("2027-03-31T21:59:59Z");

    @Mock
    private LabelMapper labelMapper;

    @Mock
    private TicketEmbeddedMapper ticketEmbeddedMapper;

    @Mock
    private ProjectMapper projectMapper;

    @Mock
    private BoardMapper boardMapper;

    @Mock
    private BlobUrlRewriterMapper blobUrlRewriterMapper;

    @Mock
    private TicketComplianceLinkReader ticketComplianceLinkReader;

    @Mock
    private TicketSeriesReader ticketSeriesReader;

    @Mock
    private PlaybookQueryService playbookQueryService;

    @Mock
    private RunbookQueryService runbookQueryService;

    @Mock
    private AgentTicketRunReader agentTicketRunReader;

    @InjectMocks
    private TicketMapper ticketMapper;

    private final UUID organizationId = UUID.randomUUID();

    private final UUID readerId = UUID.randomUUID();

    private static TicketExpiration storedExpiration(UUID assetId, UUID previousTicketId) {
        return TicketExpiration.builder()
                .type(TicketExpirationType.DOMAIN)
                .expiresAt(EXPIRES_AT)
                .firstReminderDays(60)
                .renewalMonths(12)
                .assetId(assetId)
                .previousTicketId(previousTicketId)
                .build();
    }

    private static TicketComplianceLinksInternal linksWithAssets(Map<UUID, ComplianceAssetSummaryResponse> assets) {
        return new TicketComplianceLinksInternal(Map.of(), Map.of(), assets);
    }

    private Ticket anExpirationTicket(TicketExpiration expiration) {
        Board board = Board.builder().name("Ops").prefix("OPS").build();
        board.setId(UUID.randomUUID());
        board.setOrganizationId(organizationId);
        Ticket ticket = Ticket.builder().title("Renew korur.com").key("OPS-7").type(TicketType.EXPIRATION)
                .board(board).build();
        ticket.setId(UUID.randomUUID());
        ticket.setExpiration(expiration);
        return ticket;
    }

    @Nested
    @DisplayName("Mapping the expiration details of a create request")
    class ToExpiration {

        @Test
        @DisplayName("Every sent field is copied and the previous ticket stays empty")
        void request_copiesEveryFieldWithoutPreviousTicket() {
            // Arrange
            UUID assetId = UUID.randomUUID();
            TicketExpirationRequest request = new TicketExpirationRequest(TicketExpirationType.CERTIFICATE,
                    EXPIRES_AT, 90, 24, assetId);

            // Act
            TicketExpiration expiration = ticketMapper.toExpiration(request);

            // Assert
            assertThat(expiration.getType()).isEqualTo(TicketExpirationType.CERTIFICATE);
            assertThat(expiration.getExpiresAt()).isEqualTo(EXPIRES_AT);
            assertThat(expiration.getFirstReminderDays()).isEqualTo(90);
            assertThat(expiration.getRenewalMonths()).isEqualTo(24);
            assertThat(expiration.getAssetId()).isEqualTo(assetId);
            assertThat(expiration.getPreviousTicketId()).isNull();
        }
    }

    @Nested
    @DisplayName("Replacing the expiration details on an update")
    class UpdateExpiration {

        @Test
        @DisplayName("The sent details replace the stored ones whole, nulls clear, and the previous ticket stays")
        void request_replacesWholeAndKeepsPreviousTicket() {
            // Arrange: a yearly renewal with an asset becomes a one-off without one.
            UUID previousTicketId = UUID.randomUUID();
            TicketExpiration expiration = storedExpiration(UUID.randomUUID(), previousTicketId);
            Instant newExpiry = Instant.parse("2028-01-15T22:59:59Z");
            TicketExpirationRequest request = new TicketExpirationRequest(TicketExpirationType.SUBSCRIPTION,
                    newExpiry, 30, null, null);

            // Act
            ticketMapper.updateExpiration(expiration, request);

            // Assert
            assertThat(expiration.getType()).isEqualTo(TicketExpirationType.SUBSCRIPTION);
            assertThat(expiration.getExpiresAt()).isEqualTo(newExpiry);
            assertThat(expiration.getFirstReminderDays()).isEqualTo(30);
            assertThat(expiration.getRenewalMonths()).isNull();
            assertThat(expiration.getAssetId()).isNull();
            assertThat(expiration.getPreviousTicketId()).isEqualTo(previousTicketId);
        }
    }

    @Nested
    @DisplayName("Mapping the expiration details of a ticket detail")
    class ToDetailResponse {

        @Test
        @DisplayName("A reader who may see the asset gets every field, the asset and both neighbours named")
        void readableAssetAndNeighbours_mapsEveryField() {
            // Arrange: an expiration with a readable asset, a previous ticket and a next ticket.
            UUID assetId = UUID.randomUUID();
            UUID previousTicketId = UUID.randomUUID();
            Ticket ticket = anExpirationTicket(storedExpiration(assetId, previousTicketId));
            ComplianceAssetSummaryResponse asset = new ComplianceAssetSummaryResponse(assetId, "KAST-03",
                    "korur.com domain", ComplianceAssetLevel.HIGH);
            Ticket previous = Ticket.builder().key("OPS-3").build();
            Ticket next = Ticket.builder().key("OPS-12").build();
            next.setId(UUID.randomUUID());
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket)))
                    .thenReturn(linksWithAssets(Map.of(assetId, asset)));
            when(ticketSeriesReader.findPreviousTicket(previousTicketId)).thenReturn(previous);
            when(ticketSeriesReader.findNextExpirationTicket(ticket.getId())).thenReturn(next);

            // Act
            TicketExpirationResponse response = ticketMapper.toDetailResponse(ticket, readerId).expiration();

            // Assert
            assertThat(response.type()).isEqualTo(TicketExpirationType.DOMAIN);
            assertThat(response.expiresAt()).isEqualTo(EXPIRES_AT);
            assertThat(response.firstReminderDays()).isEqualTo(60);
            assertThat(response.renewalMonths()).isEqualTo(12);
            assertThat(response.assetId()).isEqualTo(assetId);
            assertThat(response.assetKey()).isEqualTo("KAST-03");
            assertThat(response.assetName()).isEqualTo("korur.com domain");
            assertThat(response.previousTicketId()).isEqualTo(previousTicketId);
            assertThat(response.previousTicketKey()).isEqualTo("OPS-3");
            assertThat(response.nextTicketId()).isEqualTo(next.getId());
            assertThat(response.nextTicketKey()).isEqualTo("OPS-12");
        }

        @Test
        @DisplayName("A guest, or an asset or previous ticket deleted since, is named by its id alone")
        void missingSummaryAndPreviousTicket_namesThemByIdAlone() {
            // Arrange: no summary was read for the asset, the previous ticket is gone and no next ticket exists.
            UUID assetId = UUID.randomUUID();
            UUID previousTicketId = UUID.randomUUID();
            Ticket ticket = anExpirationTicket(storedExpiration(assetId, previousTicketId));
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket)))
                    .thenReturn(linksWithAssets(Map.of()));

            // Act
            TicketExpirationResponse response = ticketMapper.toDetailResponse(ticket, readerId).expiration();

            // Assert
            assertThat(response.assetId()).isEqualTo(assetId);
            assertThat(response.assetKey()).isNull();
            assertThat(response.assetName()).isNull();
            assertThat(response.previousTicketId()).isEqualTo(previousTicketId);
            assertThat(response.previousTicketKey()).isNull();
            assertThat(response.nextTicketId()).isNull();
            assertThat(response.nextTicketKey()).isNull();
        }

        @Test
        @DisplayName("A ticket of another type shows no expiration details and reads no neighbours")
        void noExpiration_mapsToNull() {
            // Arrange
            Ticket ticket = anExpirationTicket(null);
            ticket.setType(TicketType.BUG);
            when(ticketComplianceLinkReader.readLinks(organizationId, readerId, List.of(ticket)))
                    .thenReturn(linksWithAssets(Map.of()));

            // Act
            TicketExpirationResponse response = ticketMapper.toDetailResponse(ticket, readerId).expiration();

            // Assert
            assertThat(response).isNull();
            verifyNoInteractions(ticketSeriesReader);
        }
    }

    @Nested
    @DisplayName("Mapping the expiration columns of the ticket lists")
    class ListResponses {

        @Test
        @DisplayName("The board list row of an expiration ticket shows its expiration type and expiry")
        void boardList_showsExpirationTypeAndExpiry() {
            // Arrange
            Ticket ticket = anExpirationTicket(storedExpiration(null, null));

            // Act
            TicketListResponse response = ticketMapper.toListResponsesWithoutLinks(List.of(ticket)).get(0);

            // Assert
            assertThat(response.expirationType()).isEqualTo(TicketExpirationType.DOMAIN);
            assertThat(response.expiresAt()).isEqualTo(EXPIRES_AT);
        }

        @Test
        @DisplayName("The cross-board row of an expiration ticket shows its expiration type and expiry")
        void crossBoardList_showsExpirationTypeAndExpiry() {
            // Arrange
            Ticket ticket = anExpirationTicket(storedExpiration(null, null));

            // Act
            AllTicketListResponse response = ticketMapper.toAllTicketListResponses(List.of(ticket)).get(0);

            // Assert
            assertThat(response.expirationType()).isEqualTo(TicketExpirationType.DOMAIN);
            assertThat(response.expiresAt()).isEqualTo(EXPIRES_AT);
        }

        @Test
        @DisplayName("A row of another type shows neither")
        void otherType_showsNeither() {
            // Arrange
            Ticket ticket = anExpirationTicket(null);
            ticket.setType(TicketType.BUG);

            // Act
            AllTicketListResponse crossBoardRow = ticketMapper.toAllTicketListResponses(List.of(ticket)).get(0);
            TicketListResponse boardRow = ticketMapper.toListResponsesWithoutLinks(List.of(ticket)).get(0);

            // Assert
            assertThat(crossBoardRow.expirationType()).isNull();
            assertThat(crossBoardRow.expiresAt()).isNull();
            assertThat(boardRow.expirationType()).isNull();
            assertThat(boardRow.expiresAt()).isNull();
        }
    }
}
