package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketExpirationPlannedReminderInternal;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationPlannedReminderResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRecipientResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationReminderResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRemindersResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationRecipientHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationReminderPlanner;
import com.korur.oba.apps.kazan.ticket.properties.KazanWebProperties;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Pins every field of the reminder email of an expiration ticket and of its sent and planned reminders.
 */
@DisplayName("Building the reminder email of an expiration ticket")
class TicketExpirationReminderMapperUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:00:00Z");

    private final UserQueryService userQueryService = mock(UserQueryService.class);
    private final TicketExpirationRecipientHelper ticketExpirationRecipientHelper =
            mock(TicketExpirationRecipientHelper.class);
    private final TicketExpirationReminderPlanner ticketExpirationReminderPlanner =
            mock(TicketExpirationReminderPlanner.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final TicketExpirationReminderMapper mapper = new TicketExpirationReminderMapper(
            new KazanWebProperties("https://kazan.test.korur.com/"), userQueryService,
            ticketExpirationRecipientHelper, ticketExpirationReminderPlanner, clock);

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
            // Act: the reminder email for a thing that expires in 20 days is built.
            OutboxCreateDTO outboxEvent = mapper.toReminderEmail("assignee@example.com", ticket(), 30, 20L);

            // Assert: every field asks to renew, with the day in UTC, the days left and the ticket link.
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
            // Arrange: an environment whose configured web origin ends without a slash.
            TicketExpirationReminderMapper mapperWithPlainOrigin =
                    new TicketExpirationReminderMapper(new KazanWebProperties("https://kazan.test.korur.com"),
                            userQueryService, ticketExpirationRecipientHelper, ticketExpirationReminderPlanner,
                            clock);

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
            // Act: the reminder email for a thing that has expired is built.
            OutboxCreateDTO outboxEvent = mapper.toReminderEmail("assignee@example.com", ticket(), 0, 0L);

            // Assert: the email says it expired and to open an INCIDENT if production is affected.
            Map<String, String> variables = ((EmailRequest) outboxEvent.payload()).variables();
            assertThat(variables).containsEntry("state", "expired on");
            assertThat(variables).containsEntry("daysLeft", "0");
            assertThat(variables).containsEntry("action",
                    "Renew it now. If production is affected, open an INCIDENT ticket.");
        }
    }

    @Nested
    @DisplayName("Showing the sent and planned reminders without email addresses")
    class ToRemindersResponse {

        private static User person(String firstName, String lastName) {
            return User.builder()
                    .id(UUID.randomUUID())
                    .email("hidden@example.com")
                    .profile(UserProfile.builder().firstName(firstName).lastName(lastName).build())
                    .build();
        }

        @Test
        @DisplayName("Sent and planned reminders carry every field and name people without their email address")
        void sentAndPlanned_fillEveryField() {
            // Arrange: two reminders of one person and a planned step for another
            UUID organizationId = UUID.randomUUID();
            User reminded = person("Ayse", "Skills");
            User planned = person("Mert", null);
            Instant expiresAt = Instant.parse("2027-01-09T21:59:59.999Z");
            Instant sentAt = Instant.parse("2026-12-20T07:00:02Z");
            TicketExpirationReminder newest = TicketExpirationReminder.builder().organizationId(organizationId)
                    .recipientId(reminded.getId()).expiresAt(expiresAt).leadDays(30).createdAt(sentAt).build();
            TicketExpirationReminder older = TicketExpirationReminder.builder().organizationId(organizationId)
                    .recipientId(reminded.getId()).expiresAt(expiresAt.minusSeconds(86400)).leadDays(90)
                    .createdAt(sentAt.minusSeconds(86400)).build();
            Instant dueAt = Instant.parse("2027-01-02T21:59:59.999Z");
            Ticket ticket = ticket();
            List<TicketExpirationReminder> sentReminders = List.of(newest, older);
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(reminded.getId())))
                    .thenReturn(List.of(reminded));
            when(ticketExpirationRecipientHelper.findRecipients(ticket)).thenReturn(List.of(planned));
            when(ticketExpirationReminderPlanner.planned(ticket, NOW, List.of(planned), sentReminders))
                    .thenReturn(List.of(new TicketExpirationPlannedReminderInternal(7, dueAt, List.of(planned))));

            // Act: the reminders of the ticket are mapped.
            TicketExpirationRemindersResponse response = mapper.toRemindersResponse(ticket, sentReminders);

            // Assert: both rows carry every field and name people from their profile only.
            assertThat(response.sent()).hasSize(2);
            TicketExpirationReminderResponse sent = response.sent().get(0);
            assertThat(sent.recipientId()).isEqualTo(reminded.getId());
            assertThat(sent.recipientFirstName()).isEqualTo("Ayse");
            assertThat(sent.recipientLastName()).isEqualTo("Skills");
            assertThat(sent.leadDays()).isEqualTo(30);
            assertThat(sent.expiresAt()).isEqualTo(expiresAt);
            assertThat(sent.sentAt()).isEqualTo(sentAt);
            assertThat(response.sent().get(1).leadDays()).isEqualTo(90);
            TicketExpirationPlannedReminderResponse step = response.planned().get(0);
            assertThat(step.leadDays()).isEqualTo(7);
            assertThat(step.dueAt()).isEqualTo(dueAt);
            TicketExpirationRecipientResponse recipient = step.recipients().get(0);
            assertThat(recipient.userId()).isEqualTo(planned.getId());
            assertThat(recipient.firstName()).isEqualTo("Mert");
            assertThat(recipient.lastName()).isNull();
        }

        @Test
        @DisplayName("A person deleted since the reminder still shows by name, never with an email address")
        void deletedRecipient_keepsTheName() {
            // Arrange: the person reminded was deleted since, and the lookup includes deleted people
            UUID organizationId = UUID.randomUUID();
            User deleted = person("Ayse", "Skills");
            TicketExpirationReminder reminder = TicketExpirationReminder.builder().organizationId(organizationId)
                    .recipientId(deleted.getId()).expiresAt(Instant.parse("2027-01-09T21:59:59.999Z")).leadDays(0)
                    .build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(deleted.getId())))
                    .thenReturn(List.of(deleted));

            // Act: the reminder of the ticket is mapped.
            TicketExpirationRemindersResponse response = mapper.toRemindersResponse(ticket(), List.of(reminder));

            // Assert: the row keeps the name, and only people of the reminders' organization are looked up
            assertThat(response.sent().get(0).recipientId()).isEqualTo(deleted.getId());
            assertThat(response.sent().get(0).recipientFirstName()).isEqualTo("Ayse");
            assertThat(response.sent().get(0).recipientLastName()).isEqualTo("Skills");
            assertThat(response.planned()).isEmpty();
            verify(userQueryService, never()).getUserEntitiesByIds(any());
        }

        @Test
        @DisplayName("A person not found in the organization, or without a profile, shows without a name")
        void personNotFoundOrWithoutProfile_hasNoName() {
            // Arrange: one person reminded is not found in the organization, another has no profile.
            UUID organizationId = UUID.randomUUID();
            UUID unknownId = UUID.randomUUID();
            User withoutProfile = User.builder().id(UUID.randomUUID()).email("hidden@example.com").build();
            Instant expiresAt = Instant.parse("2027-01-09T21:59:59.999Z");
            TicketExpirationReminder first = TicketExpirationReminder.builder().organizationId(organizationId)
                    .recipientId(unknownId).expiresAt(expiresAt).leadDays(7).build();
            TicketExpirationReminder second = TicketExpirationReminder.builder().organizationId(organizationId)
                    .recipientId(withoutProfile.getId()).expiresAt(expiresAt).leadDays(1).build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId,
                    List.of(unknownId, withoutProfile.getId()))).thenReturn(List.of(withoutProfile));

            // Act: the reminders of the ticket are mapped.
            TicketExpirationRemindersResponse response = mapper.toRemindersResponse(ticket(), List.of(first, second));

            // Assert: neither row shows a first or last name.
            assertThat(response.sent()).extracting(TicketExpirationReminderResponse::recipientFirstName)
                    .containsExactly(null, null);
            assertThat(response.sent()).extracting(TicketExpirationReminderResponse::recipientLastName)
                    .containsExactly(null, null);
        }

        @Test
        @DisplayName("A planned recipient without a profile shows without a first and last name")
        void plannedRecipientWithoutProfile_hasNoName() {
            // Arrange: the person a step is still to reach has no profile.
            User withoutProfile = User.builder().id(UUID.randomUUID()).email("hidden@example.com").build();
            TicketExpirationPlannedReminderInternal step = new TicketExpirationPlannedReminderInternal(1,
                    Instant.parse("2027-01-08T21:59:59.999Z"), List.of(withoutProfile));
            Ticket ticket = ticket();
            when(ticketExpirationRecipientHelper.findRecipients(ticket)).thenReturn(List.of(withoutProfile));
            when(ticketExpirationReminderPlanner.planned(ticket, NOW, List.of(withoutProfile), List.of()))
                    .thenReturn(List.of(step));

            // Act: the planned steps of the ticket are mapped.
            TicketExpirationRemindersResponse response = mapper.toRemindersResponse(ticket, List.of());

            // Assert: the recipient is named by id alone.
            TicketExpirationRecipientResponse recipient = response.planned().get(0).recipients().get(0);
            assertThat(recipient.userId()).isEqualTo(withoutProfile.getId());
            assertThat(recipient.firstName()).isNull();
            assertThat(recipient.lastName()).isNull();
        }

        @Test
        @DisplayName("A ticket without sent reminders looks up nobody")
        void nothingSent_looksUpNobody() {
            // Act: a ticket without sent reminders is mapped.
            TicketExpirationRemindersResponse response = mapper.toRemindersResponse(ticket(), List.of());

            // Assert: no sent rows show and nobody is looked up.
            assertThat(response.sent()).isEmpty();
            verifyNoInteractions(userQueryService);
        }
    }
}
