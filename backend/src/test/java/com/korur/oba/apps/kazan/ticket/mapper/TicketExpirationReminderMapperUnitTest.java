package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.properties.KazanWebProperties;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;

/**
 * Pins every field of the reminder email of an expiration ticket.
 */
@DisplayName("Building the reminder email of an expiration ticket")
class TicketExpirationReminderMapperUnitTest {

    private final TicketExpirationReminderMapper mapper =
            new TicketExpirationReminderMapper(new KazanWebProperties("https://kazan.test.korur.com/"));

    private static Ticket ticket() {
        return Ticket.builder()
                .key("KZN-88")
                .board(Board.builder().slug("platform").build())
                .title("Renew the wildcard certificate")
                .type(TicketType.EXPIRATION)
                .expiration(TicketExpiration.builder()
                        .type(TicketExpirationType.CERTIFICATE)
                        .expiresAt(Instant.parse("2027-01-09T21:59:59.999Z"))
                        .firstReminderDays(90)
                        .build())
                .build();
    }

    @Nested
    @DisplayName("toReminderEmail")
    class ToReminderEmail {

        @Test
        @DisplayName("A coming expiry asks to renew, with the day in UTC, the days left and this environment's ticket link")
        void comingExpiry_fillsEveryField() {
            // Act
            OutboxCreateDTO outboxEvent = mapper.toReminderEmail("assignee@example.com", ticket(), 30, 20L);

            // Assert
            assertThat(outboxEvent.outboxEventType()).isEqualTo(OutboxEventType.KAZAN_TICKET_EXPIRATION_EMAIL);
            assertThat(outboxEvent.connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.NOTIFICATION);
            EmailRequest email = (EmailRequest) outboxEvent.payload();
            assertThat(email.emailTemplateType()).isEqualTo(EmailTemplateType.TICKET_EXPIRATION_REMINDER);
            assertThat(email.recipients()).containsExactly("assignee@example.com");
            assertThat(email.sender()).isNull();
            assertThat(email.attachments()).isNull();
            assertThat(email.variables()).containsExactlyInAnyOrderEntriesOf(Map.of(
                    "ticketKey", "KZN-88",
                    "ticketTitle", "Renew the wildcard certificate",
                    "expirationType", "Certificate",
                    "state", "expires on",
                    "expiryDate", "2027-01-09 (UTC)",
                    "daysLeft", "20",
                    "action", "Renew it before it expires and move the ticket to Done.",
                    "link", "https://kazan.test.korur.com/board/platform/ticket/KZN-88"));
        }

        @Test
        @DisplayName("A web origin without a trailing slash gives the same ticket link")
        void originWithoutTrailingSlash_givesTheSameLink() {
            // Arrange
            // An environment whose configured web origin ends without a slash.
            TicketExpirationReminderMapper mapperWithPlainOrigin =
                    new TicketExpirationReminderMapper(new KazanWebProperties("https://kazan.test.korur.com"));

            // Act: the reminder email is built.
            OutboxCreateDTO outboxEvent = mapperWithPlainOrigin.toReminderEmail("assignee@example.com", ticket(), 30,
                    20L);

            // Assert: the link has one slash between the origin and the board path.
            Map<String, String> variables = ((EmailRequest) outboxEvent.payload()).variables();
            assertThat(variables).containsEntry("link", "https://kazan.test.korur.com/board/platform/ticket/KZN-88");
        }

        @Test
        @DisplayName("An expired thing says it expired and to open an INCIDENT if production is affected")
        void expired_saysToOpenAnIncident() {
            // Act
            OutboxCreateDTO outboxEvent = mapper.toReminderEmail("assignee@example.com", ticket(), 0, 0L);

            // Assert
            Map<String, String> variables = ((EmailRequest) outboxEvent.payload()).variables();
            assertThat(variables).containsEntry("state", "expired on");
            assertThat(variables).containsEntry("daysLeft", "0");
            assertThat(variables).containsEntry("action",
                    "Renew it now. If production is affected, open an INCIDENT ticket.");
        }
    }
}
