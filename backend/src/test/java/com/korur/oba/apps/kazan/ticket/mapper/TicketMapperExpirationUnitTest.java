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

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.mapper.BoardMapper;
import com.korur.oba.apps.kazan.label.mapper.LabelMapper;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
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
}
