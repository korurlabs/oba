package com.korur.oba.connect.inbox.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.response.InboxActorResponse;
import com.korur.oba.connect.inbox.dto.response.InboxNotificationResponse;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Checks what {@link InboxNotificationMapper} shows of a notification and of the person who caused it.
 *
 * Bigger picture:
 * Guests read these responses, so no test may ever find an email in a name, and a page must cost one
 * lookup of names, however many people it mentions.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
class InboxNotificationMapperUnitTest {

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private InboxNotificationMapper mapper;

    private final UUID actorId = UUID.randomUUID();

    @Nested
    @DisplayName("Showing the notifications of a page")
    class ToListResponses {

        @Test
        @DisplayName("Every field of a notification reaches its response")
        void readNotification_showsEveryField() {
            // Arrange
            // A ticket was assigned by Ada, and the member has read the notification.
            UUID notificationId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-22T09:30:00Z");
            Instant readAt = Instant.parse("2026-12-22T10:15:00Z");
            InboxNotification notification = InboxNotification.builder()
                    .id(notificationId)
                    .organizationId(UUID.randomUUID())
                    .recipientId(UUID.randomUUID())
                    .actorId(actorId)
                    .app(App.KAZAN)
                    .kind(InboxNotificationKind.TICKET_ASSIGNED)
                    .subject("Renew the certificate")
                    .path("/kazan/tickets/OPS-12")
                    .createdAt(createdAt)
                    .readAt(readAt)
                    .build();
            when(userQueryService.getUserEntitiesByIds(List.of(actorId)))
                    .thenReturn(List.of(aUser(actorId, "Ada", "Lovelace")));

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(List.of(notification));

            // Assert: all eight fields carry the values of the notification.
            assertThat(responses).hasSize(1);
            InboxNotificationResponse response = responses.getFirst();
            assertThat(response.id()).isEqualTo(notificationId);
            assertThat(response.app()).isEqualTo(App.KAZAN);
            assertThat(response.kind()).isEqualTo(InboxNotificationKind.TICKET_ASSIGNED);
            assertThat(response.subject()).isEqualTo("Renew the certificate");
            assertThat(response.path()).isEqualTo("/kazan/tickets/OPS-12");
            assertThat(response.actor()).isEqualTo(new InboxActorResponse(actorId, "Ada Lovelace"));
            assertThat(response.createdAt()).isEqualTo(createdAt);
            assertThat(response.readAt()).isEqualTo(readAt);
        }

        @Test
        @DisplayName("The names of a page are read in one lookup that asks for each person once, and the order is kept")
        void severalNotificationsByTwoActors_looksUpEachActorOnceAndKeepsTheOrder() {
            // Arrange
            // Ada caused the first and the last notification, Grace the one between them.
            UUID otherActorId = UUID.randomUUID();
            InboxNotification first = aNotificationBy(actorId);
            InboxNotification second = aNotificationBy(otherActorId);
            InboxNotification third = aNotificationBy(actorId);
            // The lookup answers in another order than it was asked.
            when(userQueryService.getUserEntitiesByIds(List.of(actorId, otherActorId))).thenReturn(
                    List.of(aUser(otherActorId, "Grace", "Hopper"), aUser(actorId, "Ada", "Lovelace")));

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(List.of(first, second, third));

            // Assert
            // The notifications keep their order, each with its own actor.
            assertThat(responses).extracting(InboxNotificationResponse::id)
                    .containsExactly(first.getId(), second.getId(), third.getId());
            assertThat(responses).extracting(InboxNotificationResponse::actor).containsExactly(
                    new InboxActorResponse(actorId, "Ada Lovelace"),
                    new InboxActorResponse(otherActorId, "Grace Hopper"),
                    new InboxActorResponse(actorId, "Ada Lovelace"));
            // The names were read once, for both people together.
            verify(userQueryService).getUserEntitiesByIds(List.of(actorId, otherActorId));
            verifyNoMoreInteractions(userQueryService);
        }

        @Test
        @DisplayName("An unread notification without an actor has neither, and no name is looked up")
        void unreadNotificationWithoutActor_hasNullActorAndReadsNoName() {
            // Arrange: the system caused the notification, and the member has not read it.
            InboxNotification notification = aNotificationBy(null);

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(List.of(notification));

            // Assert: both values are null and the user lookup was never used.
            assertThat(responses).hasSize(1);
            assertThat(responses.getFirst().actor()).isNull();
            assertThat(responses.getFirst().readAt()).isNull();
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("An empty page gives an empty list and looks up no name")
        void noNotifications_givesAnEmptyListAndReadsNoName() {
            // Arrange: the page holds no notification.
            List<InboxNotification> emptyPage = List.of();

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(emptyPage);

            // Assert: nothing is listed and the user lookup was never used.
            assertThat(responses).isEmpty();
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("An actor who is not found, such as a deleted one, keeps the id without a name")
        void actorNotFound_keepsTheIdWithoutAName() {
            // Arrange: the lookup leaves the actor out.
            when(userQueryService.getUserEntitiesByIds(List.of(actorId))).thenReturn(List.of());

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(List.of(aNotificationBy(actorId)));

            // Assert: the client still learns that a person caused it.
            assertThat(responses.getFirst().actor()).isEqualTo(new InboxActorResponse(actorId, null));
        }

        @ParameterizedTest(name = "first name [{0}], last name [{1}] shows [{2}]")
        @CsvSource(nullValues = "null", value = {
                "null, null, null",
                "'', '  ', null",
                "' Ada ', null, Ada",
                "'  ', ' Lovelace ', Lovelace"
        })
        @DisplayName("The name holds only the filled-in parts, trimmed, and is null when there are none")
        void incompleteName_showsTheFilledInPartsAndNeverTheEmail(String firstName, String lastName,
                                                                   String expectedName) {
            // Arrange: the actor has an email, but not a full name.
            when(userQueryService.getUserEntitiesByIds(List.of(actorId)))
                    .thenReturn(List.of(aUser(actorId, firstName, lastName)));

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(List.of(aNotificationBy(actorId)));

            // Assert: the name is what the profile holds, never the email.
            assertThat(responses.getFirst().actor()).isEqualTo(new InboxActorResponse(actorId, expectedName));
        }

        @Test
        @DisplayName("An actor without a profile has no name, and the email is not shown instead")
        void actorWithoutProfile_hasNoName() {
            // Arrange: the actor has an email, but no profile.
            User actor = User.builder().id(actorId).email("ada@example.com").profile(null).build();
            when(userQueryService.getUserEntitiesByIds(List.of(actorId))).thenReturn(List.of(actor));

            // Act: the page is mapped.
            List<InboxNotificationResponse> responses = mapper.toListResponses(List.of(aNotificationBy(actorId)));

            // Assert: only the id is shown.
            assertThat(responses.getFirst().actor()).isEqualTo(new InboxActorResponse(actorId, null));
        }
    }

    // An unread notification caused by this person, or by the system when the actor is null.
    private InboxNotification aNotificationBy(UUID actor) {
        return InboxNotification.builder()
                .id(UUID.randomUUID())
                .actorId(actor)
                .build();
    }

    // A person with an email and these name parts, each of which may be null.
    private User aUser(UUID id, String firstName, String lastName) {
        return User.builder()
                .id(id)
                .email("person@example.com")
                .profile(UserProfile.builder().firstName(firstName).lastName(lastName).build())
                .build();
    }
}
