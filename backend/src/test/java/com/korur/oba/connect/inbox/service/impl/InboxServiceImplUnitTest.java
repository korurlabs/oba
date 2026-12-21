package com.korur.oba.connect.inbox.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.InboxNotifyCommand;
import com.korur.oba.connect.inbox.entity.InboxNotification;
import com.korur.oba.connect.inbox.enums.InboxNotificationKind;
import com.korur.oba.connect.inbox.event.InboxChangedEvent;
import com.korur.oba.connect.inbox.repository.InboxNotificationRepository;
import com.korur.oba.connect.inbox.validator.InboxNotificationValidator;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Proves who gets a notification in the inbox, what it holds and when the change is announced.
 *
 * Bigger picture:
 * The rules of the subject and the path have their own test at the validator. Here the validator
 * is a mock, so a refusal shows only that nothing is looked up, stored or announced after it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
class InboxServiceImplUnitTest {

    private static final String SUBJECT = "Prepare the release";
    private static final String PATH = "/tickets/1";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID actor = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID bram = UUID.randomUUID();
    private final UUID agent = UUID.randomUUID();

    @Mock
    private InboxNotificationRepository inboxNotificationRepository;

    @Mock
    private InboxNotificationValidator inboxNotificationValidator;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private LoggingService loggingService;

    @Captor
    private ArgumentCaptor<List<InboxNotification>> storedNotifications;

    private InboxServiceImpl inboxService;

    @BeforeEach
    void setUp() {
        inboxService = new InboxServiceImpl(inboxNotificationRepository,
                inboxNotificationValidator, userQueryService, applicationEventPublisher,
                loggingService);
    }

    private InboxNotifyCommand aNotificationFor(UUID... recipients) {
        return new InboxNotifyCommand(organizationId, actor, Arrays.asList(recipients), App.KAZAN,
                InboxNotificationKind.TICKET_ASSIGNED, SUBJECT, PATH);
    }

    private User aPerson(UUID id) {
        return User.builder().id(id).kind(UserKind.HUMAN).build();
    }

    private User anAgent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT).build();
    }

    @Nested
    @DisplayName("Notifying people in their inbox")
    class Notify {

        @Test
        @DisplayName("Each of two people gets one unread notification with what the producer gave")
        void twoPeople_getOneUnreadNotificationEach() {
            // Arrange: a user assigned a ticket to Anna and Bram.
            when(userQueryService.getUserEntitiesByIds(List.of(anna, bram)))
                    .thenReturn(List.of(aPerson(anna), aPerson(bram)));

            // Act: the producer notifies both.
            inboxService.notify(aNotificationFor(anna, bram));

            // Assert
            // One notification is stored for Anna and one for Bram.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna, bram);

            // Both hold what the producer gave, and nobody has read them yet.
            assertThat(storedNotifications.getValue()).allSatisfy(notification -> {
                assertThat(notification.getOrganizationId()).isEqualTo(organizationId);
                assertThat(notification.getActorId()).isEqualTo(actor);
                assertThat(notification.getApp()).isEqualTo(App.KAZAN);
                assertThat(notification.getKind())
                        .isEqualTo(InboxNotificationKind.TICKET_ASSIGNED);
                assertThat(notification.getSubject()).isEqualTo(SUBJECT);
                assertThat(notification.getPath()).isEqualTo(PATH);
                assertThat(notification.getReadAt()).isNull();
            });
        }

        @Test
        @DisplayName("The user who caused the notification does not receive it")
        void actorAmongTheRecipients_getsNoNotification() {
            // Arrange: the actor assigned the ticket to Anna and to themselves.
            when(userQueryService.getUserEntitiesByIds(List.of(anna)))
                    .thenReturn(List.of(aPerson(anna)));

            // Act: the producer notifies both.
            inboxService.notify(aNotificationFor(actor, anna));

            // Assert: only Anna gets a notification.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna);
        }

        @Test
        @DisplayName("A person named twice gets one notification")
        void personNamedTwice_getsOneNotification() {
            // Arrange: the producer named Anna twice, with Bram in between.
            when(userQueryService.getUserEntitiesByIds(List.of(anna, bram)))
                    .thenReturn(List.of(aPerson(anna), aPerson(bram)));

            // Act: the producer notifies the people it named.
            inboxService.notify(aNotificationFor(anna, bram, anna));

            // Assert: Anna and Bram get one notification each.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna, bram);
        }

        @Test
        @DisplayName("An agent gets no notification, because it reads no inbox")
        void agentAmongTheRecipients_getsNoNotification() {
            // Arrange: the ticket was assigned to an agent and to Anna.
            when(userQueryService.getUserEntitiesByIds(List.of(agent, anna)))
                    .thenReturn(List.of(anAgent(agent), aPerson(anna)));

            // Act: the producer notifies both.
            inboxService.notify(aNotificationFor(agent, anna));

            // Assert: only Anna gets a notification.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna);
        }

        @Test
        @DisplayName("A notification caused by the system reaches everyone and names no actor")
        void noActor_reachesEveryoneWithoutAnActor() {
            // Arrange: the system, not a user, caused a notification for Anna and Bram.
            InboxNotifyCommand notification = new InboxNotifyCommand(organizationId, null,
                    List.of(anna, bram), App.KAZAN, InboxNotificationKind.TICKET_ASSIGNED,
                    SUBJECT, PATH);
            when(userQueryService.getUserEntitiesByIds(List.of(anna, bram)))
                    .thenReturn(List.of(aPerson(anna), aPerson(bram)));

            // Act: the producer notifies both.
            inboxService.notify(notification);

            // Assert: both get a notification without an actor.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna, bram);
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getActorId)
                    .containsOnlyNulls();
        }

        @Test
        @DisplayName("An unknown or deleted user gets no notification, and the others keep theirs")
        void unknownRecipient_isSkippedAndOthersAreNotified() {
            // Arrange: Bram has been deleted, so only Anna is found.
            when(userQueryService.getUserEntitiesByIds(List.of(bram, anna)))
                    .thenReturn(List.of(aPerson(anna)));

            // Act: the producer notifies both.
            inboxService.notify(aNotificationFor(bram, anna));

            // Assert: only Anna gets a notification.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna);
        }

        @Test
        @DisplayName("An empty entry among the recipients is skipped and never looked up")
        void emptyEntryAmongTheRecipients_isNeverLookedUp() {
            // Arrange: the producer's list holds an empty entry next to Anna.
            when(userQueryService.getUserEntitiesByIds(anyList()))
                    .thenReturn(List.of(aPerson(anna)));

            // Act: the producer notifies the list.
            inboxService.notify(aNotificationFor(null, anna));

            // Assert
            // Only Anna is looked up.
            verify(userQueryService).getUserEntitiesByIds(List.of(anna));

            // Only Anna gets a notification.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna);
        }

        @Test
        @DisplayName("Notifications and announcement keep the order the producer gave")
        void usersFoundInAnotherOrder_keepTheGivenOrder() {
            // Arrange: the lookup returns Bram before Anna, although Anna was named first.
            when(userQueryService.getUserEntitiesByIds(List.of(anna, bram)))
                    .thenReturn(List.of(aPerson(bram), aPerson(anna)));

            // Act: the producer notifies Anna and Bram.
            inboxService.notify(aNotificationFor(anna, bram));

            // Assert: Anna comes first in the stored notifications and in the announcement.
            verify(inboxNotificationRepository).saveAll(storedNotifications.capture());
            assertThat(storedNotifications.getValue())
                    .extracting(InboxNotification::getRecipientId)
                    .containsExactly(anna, bram);
            verify(applicationEventPublisher).publishEvent(
                    new InboxChangedEvent(organizationId, List.of(anna, bram)));
        }

        @Test
        @DisplayName("Without recipients nothing is stored or announced")
        void noRecipients_storesAndAnnouncesNothing() {
            // Arrange: the producer found nobody to notify.
            InboxNotifyCommand notification = aNotificationFor();

            // Act: the producer notifies nobody.
            inboxService.notify(notification);

            // Assert: the notification is still checked, and no inbox changes.
            verify(inboxNotificationValidator).ensureNotificationIsValid(notification);
            verifyNoInteractions(inboxNotificationRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("When the actor is the only recipient nothing is stored or announced")
        void onlyTheActor_storesAndAnnouncesNothing() {
            // Arrange: the actor assigned the ticket to themselves.
            InboxNotifyCommand notification = aNotificationFor(actor);
            // The actor would be found, so only leaving them out keeps the inbox unchanged.
            lenient().when(userQueryService.getUserEntitiesByIds(List.of(actor)))
                    .thenReturn(List.of(aPerson(actor)));

            // Act: the producer notifies the actor.
            inboxService.notify(notification);

            // Assert: no inbox changes.
            verifyNoInteractions(inboxNotificationRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("When every recipient is an agent nothing is stored or announced")
        void onlyAgents_storesAndAnnouncesNothing() {
            // Arrange: the ticket was assigned to an agent alone.
            when(userQueryService.getUserEntitiesByIds(List.of(agent)))
                    .thenReturn(List.of(anAgent(agent)));

            // Act: the producer notifies the agent.
            inboxService.notify(aNotificationFor(agent));

            // Assert: no inbox changes.
            verifyNoInteractions(inboxNotificationRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("The announcement names exactly the people whose notification was stored")
        void someRecipientsDropped_announcesOnlyThePeopleNotified() {
            // Arrange: the ticket went to the actor, Anna, an agent and Bram.
            when(userQueryService.getUserEntitiesByIds(List.of(anna, agent, bram)))
                    .thenReturn(List.of(aPerson(anna), anAgent(agent), aPerson(bram)));

            // Act: the producer notifies all four.
            inboxService.notify(aNotificationFor(actor, anna, agent, bram));

            // Assert: one announcement names the organization, Anna and Bram.
            verify(applicationEventPublisher).publishEvent(
                    new InboxChangedEvent(organizationId, List.of(anna, bram)));
        }

        @Test
        @DisplayName("The change is announced after the notifications are stored")
        void peopleToNotify_areAnnouncedAfterStoring() {
            // Arrange: Anna is notified.
            when(userQueryService.getUserEntitiesByIds(List.of(anna)))
                    .thenReturn(List.of(aPerson(anna)));

            // Act: the producer notifies Anna.
            inboxService.notify(aNotificationFor(anna));

            // Assert: the notification is stored first and announced second.
            InOrder order = inOrder(inboxNotificationRepository, applicationEventPublisher);
            order.verify(inboxNotificationRepository).saveAll(anyList());
            order.verify(applicationEventPublisher).publishEvent(any(InboxChangedEvent.class));
        }

        @Test
        @DisplayName("A notification is checked before its recipients are looked up")
        void anyNotification_isCheckedBeforeTheLookup() {
            // Arrange: the producer has a notification for Anna.
            InboxNotifyCommand notification = aNotificationFor(anna);

            // Act: the producer notifies Anna.
            inboxService.notify(notification);

            // Assert: the check comes first and the lookup second.
            InOrder order = inOrder(inboxNotificationValidator, userQueryService);
            order.verify(inboxNotificationValidator).ensureNotificationIsValid(notification);
            order.verify(userQueryService).getUserEntitiesByIds(List.of(anna));
        }

        @Test
        @DisplayName("A refused notification fails the call, and nobody is looked up or notified")
        void refusedNotification_throwsAndChangesNothing() {
            // Arrange: the check refuses the notification.
            InboxNotifyCommand notification = aNotificationFor(anna);
            IllegalArgumentException refusal = new IllegalArgumentException("refused");
            doThrow(refusal).when(inboxNotificationValidator)
                    .ensureNotificationIsValid(notification);

            // Act: the producer notifies Anna.
            Throwable failure = catchThrowable(() -> inboxService.notify(notification));

            // Assert: the producer gets the refusal, and nothing else happened.
            assertThat(failure).isSameAs(refusal);
            verifyNoInteractions(userQueryService, inboxNotificationRepository,
                    applicationEventPublisher);
        }
    }
}
